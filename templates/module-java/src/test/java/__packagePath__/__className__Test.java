package {{package}};

import static org.junit.jupiter.api.Assertions.assertEquals;

import craftkit.api.ModuleContext;
import craftkit.testing.ModuleTestHarness;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class {{className}}Test {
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
  void joinCounterSurvivesReload() {
    // The descriptor is read from the generated craftkit.yml on the test classpath.
    ModuleContext context = harness.load(new {{className}}());
    harness.player("alice");
    assertEquals(1, context.state().getInt("joins", 0));

    ModuleContext reloaded = harness.reload("{{id}}");
    harness.player("bob");
    assertEquals(2, reloaded.state().getInt("joins", 0));
  }
}
