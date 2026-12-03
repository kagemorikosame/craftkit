package com.example.hello;

import static org.junit.jupiter.api.Assertions.assertEquals;

import craftkit.testing.ModuleTestHarness;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HelloJavaModuleTest {
  private ModuleTestHarness harness;

  @BeforeEach
  void setUp() {
    harness = ModuleTestHarness.start();
  }

  @AfterEach
  void tearDown() {
    harness.close();
  }

  @Test
  void greetingCounterSurvivesReload() {
    harness.load(new HelloJavaModule());
    harness.player("alice");
    var reloaded = harness.reload("hello-java");
    harness.player("bob");
    assertEquals(2, reloaded.state().getInt("greeted", 0));
  }
}
