/*
 * Copyright 2026 Carl Stainton
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.instanto.webapp.testkit.dom;

import java.util.ArrayList;
import java.util.List;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.core.JSArray;

/** Replaces the browser's timer and time functions with ones that call back into {@link Clock}. */
final class BrowserTimers {

  private BrowserTimers() {}

  @JSFunctor
  interface ScheduleFunction extends JSObject {
    int schedule(JSObject callback, int delay, boolean repeating);
  }

  @JSFunctor
  interface CancelFunction extends JSObject {
    void cancel(int handle);
  }

  @JSFunctor
  interface NowFunction extends JSObject {
    double now();
  }

  /*
   * Date is replaced wholesale rather than having its `now` overwritten, because TeaVM compiles
   * System.currentTimeMillis() to `new Date().getTime()`. The replacement shares Date's prototype
   * so `instanceof` and every instance method keep working.
   */
  // Avoid nested formal parameter names: TeaVM 0.16's JSBody minifier can rename
  // the captured now function to the same name as one of those parameters.
  @JSBody(
      params = {"g", "schedule", "cancel", "now", "elapsed"},
      script =
          "if (g.__webappTestkitClock) {"
              + "  throw new Error('The test clock is already installed');"
              + "}"
              + "var realDate = g.Date;"
              + "var timeOrigin = g.performance ? g.performance.now() : 0;"
              + "g.__webappTestkitClock = {"
              + "  setTimeout: g.setTimeout, clearTimeout: g.clearTimeout,"
              + "  setInterval: g.setInterval, clearInterval: g.clearInterval,"
              + "  requestAnimationFrame: g.requestAnimationFrame,"
              + "  cancelAnimationFrame: g.cancelAnimationFrame,"
              + "  Date: realDate,"
              + "  performanceNow: g.performance ? g.performance.now : null"
              + "};"
              + "g.setTimeout = function(fn, delay) {"
              + "  var extra = Array.prototype.slice.call(arguments, 2);"
              + "  return schedule(function() { fn.apply(null, extra); }, delay | 0, false);"
              + "};"
              + "g.setInterval = function(fn, delay) {"
              + "  var extra = Array.prototype.slice.call(arguments, 2);"
              + "  return schedule(function() { fn.apply(null, extra); }, delay | 0, true);"
              + "};"
              + "g.clearTimeout = function(handle) { cancel(handle | 0); };"
              + "g.clearInterval = function(handle) { cancel(handle | 0); };"
              + "g.requestAnimationFrame = function(fn) {"
              + "  return schedule(function() { fn(timeOrigin + elapsed()); }, 16, false);"
              + "};"
              + "g.cancelAnimationFrame = function(handle) { cancel(handle | 0); };"
              + "function FakeDate() {"
              + "  if (!(this instanceof FakeDate)) { return new realDate(now()).toString(); }"
              + "  switch (arguments.length) {"
              + "    case 0: return new realDate(now());"
              + "    case 1: return new realDate(arguments[0]);"
              + "    case 2: return new realDate(arguments[0], arguments[1]);"
              + "    case 3: return new realDate(arguments[0], arguments[1], arguments[2]);"
              + "    case 4: return new realDate(arguments[0], arguments[1], arguments[2], arguments[3]);"
              + "    case 5: return new realDate(arguments[0], arguments[1], arguments[2],"
              + " arguments[3], arguments[4]);"
              + "    case 6: return new realDate(arguments[0], arguments[1], arguments[2],"
              + " arguments[3], arguments[4], arguments[5]);"
              + "    default: return new realDate(arguments[0], arguments[1], arguments[2],"
              + " arguments[3], arguments[4], arguments[5], arguments[6]);"
              + "  }"
              + "}"
              + "FakeDate.prototype = realDate.prototype;"
              + "FakeDate.now = function() { return now(); };"
              + "FakeDate.parse = realDate.parse;"
              + "FakeDate.UTC = realDate.UTC;"
              + "g.Date = FakeDate;"
              + "if (g.performance) {"
              + "  g.performance.now = function() { return timeOrigin + elapsed(); };"
              + "}")
  static native void install(
      JSObject g,
      ScheduleFunction schedule,
      CancelFunction cancel,
      NowFunction now,
      NowFunction elapsed);

  @JSBody(
      params = {"g"},
      script =
          "var saved = g.__webappTestkitClock;"
              + "if (!saved) { return; }"
              + "g.setTimeout = saved.setTimeout;"
              + "g.clearTimeout = saved.clearTimeout;"
              + "g.setInterval = saved.setInterval;"
              + "g.clearInterval = saved.clearInterval;"
              + "g.requestAnimationFrame = saved.requestAnimationFrame;"
              + "g.cancelAnimationFrame = saved.cancelAnimationFrame;"
              + "g.Date = saved.Date;"
              + "if (g.performance && saved.performanceNow) {"
              + "  g.performance.now = saved.performanceNow;"
              + "}"
              + "delete g.__webappTestkitClock;")
  static native void uninstall(JSObject g);

  /** The window and every same-origin frame inside it, outermost first. */
  static List<JSObject> framesWithin(JSObject g) {
    JSArray<JSObject> found = sameOriginFrames(g);
    List<JSObject> windows = new ArrayList<>(found.getLength());
    for (int index = 0; index < found.getLength(); index++) {
      windows.add(found.get(index));
    }
    return windows;
  }

  // A worklist rather than a nested function, for the JSBody minifier note above.
  @JSBody(
      params = {"g"},
      script =
          "var found = [g], next = 0;"
              + "while (next < found.length) {"
              + "  var current = found[next++];"
              + "  for (var index = 0; index < current.frames.length; index++) {"
              + "    var child = current.frames[index];"
              + "    try { void child.document.location; } catch (crossOrigin) { continue; }"
              + "    found.push(child);"
              + "  }"
              + "}"
              + "return found;")
  private static native JSArray<JSObject> sameOriginFrames(JSObject g);

  /** The window's real current time, before any clock replaces it. */
  @JSBody(
      params = {"g"},
      script = "return g.Date.now();")
  static native double realNow(JSObject g);

  /** The window the test itself runs in. */
  @JSBody(
      params = {},
      script = "return typeof globalThis !== 'undefined' ? globalThis : window;")
  static native JSObject testWindow();

  @JSBody(
      params = {"callback"},
      script = "callback();")
  static native void run(JSObject callback);
}
