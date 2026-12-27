package com.hiremind;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

class ModuleBoundariesTest {
    @Test
    void keepModulesAcyclicAndImplementationPrivate() {
        var classes = new ClassFileImporter().withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("com.hiremind");
        slices().matching("com.hiremind.modules.(*)..").should().beFreeOfCycles()
            .allowEmptyShould(true).check(classes);
        for (var type : classes) {
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass().getPackageName();
                if (!target.startsWith("com.hiremind.modules.")) continue;
                var module = "com.hiremind.modules." + target.split("\\.")[3];
                if (type.getPackageName().startsWith(module + ".") || type.getPackageName().equals(module)) continue;
                assertThat(target).as(dependency.getDescription())
                    .matches(java.util.regex.Pattern.quote(module) + "\\.(api|events)(\\..*)?");
            }
        }
    }
}
