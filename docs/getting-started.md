# 1. Getting started

## Dependencies

Two artifacts are needed for a test that uses rules. Declare rule support **before**
`teavm-junit`:

```xml
<!-- Declared first: its classes take precedence over teavm-junit's. -->
<dependency>
  <groupId>io.instanto</groupId>
  <artifactId>instanto-teavm-extensions</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
<dependency>
  <groupId>io.instanto</groupId>
  <artifactId>webapp-testkit-dom</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <scope>test</scope>
</dependency>
<dependency>
  <groupId>org.teavm</groupId>
  <artifactId>teavm-junit</artifactId>
  <scope>test</scope>
</dependency>
```

Order matters because rule support works by shadowing classes in `teavm-junit`, and a
duplicated class is chosen by classpath order. If `teavm-junit` comes first, TeaVM's
own test entry point is compiled in and JUnit rules are skipped. That used to happen
silently. Rule support now checks the ordering while compiling and fails the build,
naming both jars.

Add `webapp-testkit-app` as well to stage a separately built application; see
[chapter 6](staged-applications.md).

## The browser

These are real browser tests. TeaVM does not bundle a browser, so one must be
installed and on the path. Surefire selects it:

```xml
<systemPropertyVariables>
  <teavm.junit.target>${project.build.directory}/js-tests</teavm.junit.target>
  <teavm.junit.js.runner>browser-chrome</teavm.junit.js.runner>
</systemPropertyVariables>
```

`browser-firefox` is the other supported value.

## A first test

```java
@RunWith(TeaVMTestRunner.class)
@SkipJVM
public class GreetingTest {

  @Rule public DomRule dom = new DomRule();

  @Test
  public void greets() {
    Dom.render("<h1>Hello</h1>");

    expect(Dom.findByRole("heading", "Hello")).toBeVisible();
  }
}
```

`@RunWith(TeaVMTestRunner.class)` compiles the test to JavaScript and runs it in the
browser. `@SkipJVM` stops it also running on the JVM, where there is no document.
`DomRule` removes the test's container afterwards, so the next test starts from an
empty page.

`Dom.render` is for small fixtures. Real subjects arrive in one of two ways, covered
next.

## Compiler modes

TeaVM's JUnit runner has two separate switches. `teavm.junit.optimized`
compiles at `FULL`; `teavm.junit.minified` minifies at `SIMPLE`. Without either,
tests compile at `SIMPLE`, unminified. This project's CI runs the browser tests
with minification on and optimisation off, in JavaScript and Wasm GC:

```sh
mvn -Pteavm-browser-tests -Dinstanto.teavm.threadLocalChecks=true \
  -Dteavm.junit.optimized=false -Dteavm.junit.minified=true test
```

TeaVM compiler faults that affect Instanto libraries, with their fixes and state
upstream, are listed in
[instanto-teavm's TeaVM issues](https://github.com/instanto-io/instanto-teavm/tree/main/teavm-issues).

## Testing across frames

Each iframe has its own DOM constructors. An input created in a child frame is
an instance of the child window's `HTMLInputElement`, not the parent's, so
TeaVM's casts reject it. webapp-testkit-dom's `DomRealmPlugin` makes casts to DOM
types accept a node through its own window's constructor, in JavaScript and
Wasm GC. Casts to the wrong element type still fail, and casts of other
JavaScript objects keep their normal checks. `DomRealmTeaVmTest` covers it.
