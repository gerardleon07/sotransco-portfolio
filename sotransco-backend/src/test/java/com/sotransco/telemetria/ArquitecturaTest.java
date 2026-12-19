package com.sotransco.telemetria;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.Test;

class ArquitecturaTest {
    private static final JavaClasses PRODUCCION =
            new ClassFileImporter()
                    .withImportOption(new ImportOption.DoNotIncludeTests())
                    .importPackages("com.sotransco.telemetria");

    @Test
    void dominioIndependienteDeAdaptadoresYFrameworks() {
        noClasses()
                .that()
                .resideInAnyPackage("..dominio..", "..concurrencia..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "..web..",
                        "..sqlite..",
                        "..aplicacion..",
                        "..serial..",
                        "..config..",
                        "java.sql..",
                        "javax.sql..",
                        "org.springframework..",
                        "jakarta.servlet..")
                .check(PRODUCCION);
    }

    @Test
    void controladoresSinJdbc() {
        noClasses()
                .that()
                .resideInAPackage("..web..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("java.sql..", "javax.sql..", "..infraestructura.sqlite..")
                .check(PRODUCCION);
    }
}
