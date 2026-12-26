package fr.oreostudios.simon;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.modulith.core.ApplicationModules;

@SpringBootTest
class SimonApplicationTests {
    @Test
    void contextLoads() {}

    @Test
    void moduleBoundariesAreValid() {
        ApplicationModules.of(SimonApplication.class).verify();
    }
}
