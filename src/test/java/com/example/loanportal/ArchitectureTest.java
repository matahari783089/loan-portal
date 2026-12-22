package com.example.loanportal;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

/**
 * The rules in {@code AGENTS.md}'s "Architecture" section, checked on the compiled production classes, so that a
 * broken rule fails the build, whichever agent or person broke it. Generated code ({@code api}) is analysed but held
 * to none of the feature rules.
 */
@AnalyzeClasses(packages = "com.example.loanportal", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

	private static final String ROOT = "com.example.loanportal";

	/** Packages shared by every feature, which have no layers. */
	private static final String[] SHARED_PACKAGES = { ROOT + ".api..", ROOT + ".error..", ROOT + ".validation.." };

	private static final String[] LAYERS = { ROOT + ".*.controller..", ROOT + ".*.service..", ROOT + ".*.mapper..",
			ROOT + ".*.entity..", ROOT + ".*.repository..", ROOT + ".*.exception.." };

	/** The layers the entity may be used in: it never leaves the service layer. */
	private static final String[] ENTITY_LAYERS = { "..entity..", "..repository..", "..service..", "..mapper.." };

	@ArchTest
	static final ArchRule packagesAreByFeatureThenLayer = classes()
			.that().resideInAPackage(ROOT + ".*..")
			.and().resideOutsideOfPackages(SHARED_PACKAGES)
			.should().resideInAnyPackage(LAYERS)
			.as("Packages are by feature, then layer: " + ROOT + ".<feature>.<layer>")
			.because("AGENTS.md, Architecture: packages are by feature, then layer");

	@ArchTest
	static final ArchRule entityIsUsedOnlyInsideTheServiceLayer = noClasses()
			.that().resideOutsideOfPackages(ENTITY_LAYERS)
			.should().dependOnClassesThat().areAnnotatedWith(Entity.class)
			.as("Only the entity, repository, service and mapper packages use an @Entity class")
			.because("AGENTS.md, Architecture: the entity never leaves the service layer; the API only sees the"
					+ " generated DTOs");

	@ArchTest
	static final ArchRule controllersUseNothingFromAnEntityPackage = noClasses()
			.that().resideInAPackage("..controller..")
			.should().dependOnClassesThat().resideInAPackage("..entity..")
			.as("Controllers use nothing from an entity package")
			.because("AGENTS.md, Architecture: the API only sees the generated DTOs");

	@ArchTest
	static final ArchRule servicesNeverHandAnEntityOut = methods()
			.that().arePublic()
			.and().areDeclaredInClassesThat().areAnnotatedWith(Service.class)
			.should(neitherTakeNorReturnAnEntity())
			.as("No public method of a @Service takes or returns an @Entity class")
			.because("AGENTS.md, Architecture: the entity never leaves the service layer");

	@ArchTest
	static final ArchRule apiExceptionHandlerIsTheOnlyControllerAdvice = classes()
			.that().areMetaAnnotatedWith(ControllerAdvice.class)
			.should().haveFullyQualifiedName(ROOT + ".error.ApiExceptionHandler")
			.andShould().beAssignableTo(ResponseEntityExceptionHandler.class)
			.as("error.ApiExceptionHandler is the only @RestControllerAdvice, and extends"
					+ " ResponseEntityExceptionHandler")
			.because("AGENTS.md, Architecture: the only @RestControllerAdvice is error/ApiExceptionHandler; add to it"
					+ " rather than creating another");

	@ArchTest
	static final ArchRule controllersDeclareNoMappingsOnTheClass = noClasses()
			.that().areAnnotatedWith(RestController.class)
			.should().beMetaAnnotatedWith(RequestMapping.class)
			.as("Controllers declare no mappings of their own on the class")
			.because("AGENTS.md, Architecture: each controller declares no mappings itself, so a contract change it"
					+ " doesn't match is a compile error");

	@ArchTest
	static final ArchRule controllersDeclareNoMappingsOnMethods = noMethods()
			.that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
			.should().beMetaAnnotatedWith(RequestMapping.class)
			.as("Controllers declare no mappings of their own on their methods")
			.because("AGENTS.md, Architecture: each controller declares no mappings itself, so a contract change it"
					+ " doesn't match is a compile error");

	@ArchTest
	static final ArchRule controllersImplementOneGeneratedInterface = classes()
			.that().areAnnotatedWith(RestController.class)
			.should(implementExactlyOneGeneratedInterface())
			.as("Each controller implements one generated interface from " + ROOT + ".api")
			.because("AGENTS.md, Architecture: each controller implements one generated interface (one per api.yml"
					+ " tag)");

	private static ArchCondition<JavaMethod> neitherTakeNorReturnAnEntity() {
		return new ArchCondition<>("neither take nor return an @Entity class") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				checkType(method, method.getReturnType(), "returns", events);
				method.getParameterTypes().forEach(type -> checkType(method, type, "takes", events));
			}

			private void checkType(JavaMethod method, JavaType type, String verb, ConditionEvents events) {
				type.getAllInvolvedRawTypes().stream()
						.filter(raw -> raw.isAnnotatedWith(Entity.class))
						.forEach(entity -> events.add(SimpleConditionEvent.violated(method,
								method.getFullName() + " " + verb + " the entity " + entity.getName())));
			}
		};
	}

	private static ArchCondition<JavaClass> implementExactlyOneGeneratedInterface() {
		DescribedPredicate<JavaClass> generated = resideInAPackage(ROOT + ".api");
		return new ArchCondition<>("implement exactly one generated interface") {
			@Override
			public void check(JavaClass controller, ConditionEvents events) {
				long count = controller.getRawInterfaces().stream().filter(generated).count();
				if (count != 1) {
					events.add(SimpleConditionEvent.violated(controller, controller.getName() + " implements "
							+ count + " generated interfaces from " + ROOT + ".api"));
				}
			}
		};
	}

}
