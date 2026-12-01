package com.auditflow.worker;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Hexagonal rules (ADR 0004). */
@AnalyzeClasses(packages = "com.auditflow.worker", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule CORE_IS_FRAMEWORK_FREE = noClasses()
            .that()
            .resideInAnyPackage("..domain..", "..application..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "org.apache.kafka..", "com.mongodb..", "org.bson..");

    @ArchTest
    static final ArchRule CORE_DOES_NOT_USE_ADAPTERS = noClasses()
            .that()
            .resideInAnyPackage("..domain..", "..application..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("..adapter..", "..config..");

    @ArchTest
    static final ArchRule LLM_ONLY_THROUGH_ADAPTER = noClasses()
            .that()
            .resideOutsideOfPackages("..adapter.out.llm..", "..adapter.out.vector..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.ai..", "org.apache.pdfbox..");

    /** Spring AI's vector store and splitters are used for indexing only. */
    @ArchTest
    static final ArchRule VECTOR_STORE_ONLY_THROUGH_ADAPTER = noClasses()
            .that()
            .resideOutsideOfPackage("..adapter.out.vector..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.ai.vectorstore..", "org.springframework.ai.transformer..");
}
