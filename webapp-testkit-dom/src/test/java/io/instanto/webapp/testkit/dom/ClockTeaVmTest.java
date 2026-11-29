/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.webapp.testkit.dom;

import static io.instanto.webapp.testkit.dom.Dom.clock;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.browser.Window;
import org.teavm.jso.core.JSPromise;
import org.teavm.junit.AsyncEnabled;
import org.teavm.junit.SkipJVM;
import org.teavm.junit.TeaVMTestRunner;

/** The fake clock, which replaces the browser's timer functions while it is installed. */
@AsyncEnabled
@RunWith(TeaVMTestRunner.class)
@AsyncEnabled
@SkipJVM
public class ClockTeaVmTest {

  @After
  public void restoreTheBrowsersTimers() {
    clock().uninstall();
  }

  @Test
  public void manyTimersPreserveDueOrderAndCancellation() {
    clock().install();
    List<Integer> ran = new ArrayList<>();
    for (int i = 2000; i >= 1; i--) {
      final int value = i;
      int handle = Window.setTimeout(() -> ran.add(value), i);
      if (i % 2 == 0) Window.clearTimeout(handle);
    }
    assertEquals(1000, clock().pending());
    clock().tick(2000);
    assertEquals(1000, ran.size());
    for (int i = 0; i < ran.size(); i++) assertEquals(2 * i + 1, ran.get(i).intValue());
    assertEquals(0, clock().pending());
  }

  @Test
  public void equalDueTimersRetainSchedulingOrderWhenAnIntervalCancelsItself() {
    clock().install();
    List<String> ran = new ArrayList<>();
    int[] interval = {0};
    interval[0] =
        Window.setInterval(
            () -> {
              ran.add("interval");
              Window.clearInterval(interval[0]);
            },
            10);
    Window.setTimeout(() -> ran.add("first"), 10);
    Window.setTimeout(() -> ran.add("second"), 10);
    clock().tick(30);
    assertEquals(List.of("interval", "first", "second"), ran);
    assertEquals(0, clock().pending());
  }

  @Test
  public void runsATimeoutOnlyWhenTheClockReachesIt() {
    clock().install();
    List<String> ran = new ArrayList<>();

    Window.setTimeout(() -> ran.add("fired"), 500);

    clock().tick(499);
    assertEquals(List.of(), ran);
    clock().tick(1);
    assertEquals(List.of("fired"), ran);
  }

  @Test
  public void runsTimeoutsInDueOrderRatherThanScheduledOrder() {
    clock().install();
    List<String> ran = new ArrayList<>();

    Window.setTimeout(() -> ran.add("late"), 200);
    Window.setTimeout(() -> ran.add("early"), 100);

    clock().tick(1000);

    assertEquals(List.of("early", "late"), ran);
  }

  @Test
  public void repeatsAnIntervalOncePerPeriod() {
    clock().install();
    List<String> ran = new ArrayList<>();

    Window.setInterval(() -> ran.add("tick"), 100);

    clock().tick(350);

    assertEquals(3, ran.size());
  }

  @Test
  public void cancelsScheduledWork() {
    clock().install();
    List<String> ran = new ArrayList<>();

    int handle = Window.setTimeout(() -> ran.add("fired"), 100);
    Window.clearTimeout(handle);
    clock().tick(1000);

    assertEquals(List.of(), ran);
    assertEquals(0, clock().pending());
  }

  @Test
  public void runsWorkScheduledByAnotherCallback() {
    clock().install();
    List<String> ran = new ArrayList<>();

    Window.setTimeout(
        () -> {
          ran.add("first");
          Window.setTimeout(() -> ran.add("second"), 100);
        },
        100);

    clock().tick(200);

    assertEquals(List.of("first", "second"), ran);
  }

  @Test
  public void resumesAPromiseContinuationWhileTheClockIsInstalled() {
    clock().install();
    JSPromise<String> result =
        new JSPromise<>((resolve, reject) -> Window.setTimeout(() -> resolve.accept("ready"), 100));

    clock().tick(100);

    assertEquals("ready", result.await());
    assertTrue(clock().isInstalled());
  }

  @Test
  public void reportsATimeThatOnlyMovesWhenTheTestSaysSo() {
    clock().install().setTime(1_000_000L);

    assertEquals(1_000_000L, clock().now());
    assertEquals(1_000_000L, currentTimeFromTheBrowser());

    clock().tick(250);

    assertEquals(1_000_250L, clock().now());
    assertEquals(1_000_250L, currentTimeFromTheBrowser());
  }

  @Test
  public void javaTimeApisFollowTheClockToo() {
    clock().install().setTime(5_000_000L);

    assertEquals(5_000_000L, System.currentTimeMillis());
    assertEquals(5_000_000L, new java.util.Date().getTime());

    clock().tick(1_000);

    assertEquals(5_001_000L, System.currentTimeMillis());
    assertEquals(5_001_000L, new java.util.Date().getTime());
  }

  @Test
  public void animationFramesReceivePerformanceTimeRatherThanEpochTime() {
    clock().install().setTime(5_000_000L);
    double installed = performanceNow();
    List<Double> timestamps = new ArrayList<>();

    requestAnimationFrame(timestamps::add);
    clock().tick(16);

    assertEquals(installed + 16D, timestamps.get(0), 0D);
  }

  @Test
  public void performanceTimeCarriesOnFromTheRealReadingAndNeverRunsBackwards() {
    double before = performanceNow();
    clock().install();
    double installed = performanceNow();

    assertTrue(
        "installing does not move time back: " + before + " then " + installed,
        installed >= before);
    clock().tick(250);
    assertEquals(installed + 250D, performanceNow(), 0D);
  }

  @Test
  public void anExplicitDateStillMeansWhatItSays() {
    clock().install().setTime(5_000_000L);

    assertEquals(1_234L, new java.util.Date(1_234L).getTime());
  }

  @Test
  public void calendarDateArgumentsSurviveTheClockReplacement() {
    clock().install();
    var date = org.teavm.jso.core.JSDate.create(2020, 1, 2, 3, 4, 5, 6);
    assertEquals(2020, date.getFullYear());
    assertEquals(1, date.getMonth());
    assertEquals(2, date.getDate());
    assertEquals(3, date.getHours());
    assertEquals(4, date.getMinutes());
    assertEquals(5, date.getSeconds());
    assertEquals(6, date.getMilliseconds());
  }

  @Test
  public void countsWorkThatIsStillWaiting() {
    clock().install();

    Window.setTimeout(() -> {}, 100);
    Window.setTimeout(() -> {}, 200);

    assertEquals(2, clock().pending());
    clock().tick(150);
    assertEquals(1, clock().pending());
  }

  @Test
  public void drivesPollingCodeThroughItsCollaborator() {
    clock().install();
    CountingFeed feed = new CountingFeed();

    startPolling(feed, 250);

    assertEquals("nothing runs until the clock moves", 0, feed.refreshes);
    clock().tick(1000);
    assertEquals("four periods elapsed", 4, feed.refreshes);
  }

  @Test
  public void restoresTheBrowsersTimersOnUninstall() {
    clock().install();
    assertTrue(clock().isInstalled());

    clock().uninstall();

    assertEquals(false, clock().isInstalled());
    // A real timer can be scheduled and cancelled again without the clock intercepting it.
    Window.clearTimeout(Window.setTimeout(() -> {}, 100_000));
  }

  @Test
  public void refusesToAdvanceBeforeItIsInstalled() {
    Clock clock = clock();
    IllegalStateException failure =
        assertThrows(IllegalStateException.class, () -> clock.tick(100));

    assertTrue(failure.getMessage(), failure.getMessage().contains("Install"));
  }

  @Test
  public void refusesTwoInstallations() {
    Clock clock = clock().install();

    assertThrows(IllegalStateException.class, clock::install);
  }

  @Test
  public void discardsWaitingWorkWhenUninstalled() {
    clock().install();
    List<String> ran = new ArrayList<>();
    Window.setTimeout(() -> ran.add("fired"), 100);

    clock().uninstall();
    clock().install();
    clock().tick(1000);

    assertEquals(List.of(), ran);
  }

  /** Counting by hand, so a test of the clock does not depend on a mocking library. */
  private static final class CountingFeed implements Feed {
    private int refreshes;

    @Override
    public void refresh() {
      refreshes++;
    }
  }

  private static void startPolling(Feed feed, int period) {
    Window.setInterval(feed::refresh, period);
  }

  private static long currentTimeFromTheBrowser() {
    return (long) org.teavm.jso.core.JSDate.now();
  }

  @JSFunctor
  interface AnimationFrameCallback extends JSObject {
    void run(double timestamp);
  }

  @JSBody(
      params = {"callback"},
      script = "requestAnimationFrame(callback);")
  private static native int requestAnimationFrame(AnimationFrameCallback callback);

  @JSBody(script = "return performance.now();")
  private static native double performanceNow();

  public interface Feed {
    void refresh();
  }
}
