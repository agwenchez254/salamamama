package app.hms;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/** Fails the build when a module reaches into another module's internals or introduces a dependency cycle. */
class ModularityTests {
    private static final ApplicationModules MODULES = ApplicationModules.of(HmsBackendApplication.class);

    @Test
    void verifiesModuleBoundaries() {
        MODULES.verify();
    }

    /** Generates PlantUML component diagrams under target/spring-modulith-docs (used in the architecture doc). */
    @Test
    void writesDocumentation() {
        new Documenter(MODULES).writeModulesAsPlantUml().writeIndividualModulesAsPlantUml();
    }
}
