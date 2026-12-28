// Checks that specs and tests name the same test IDs, so that spec drift breaks the build:
//   - every TC-n.m and P-n in a table of docs/specs/LP-n-*/test-cases.md has a test whose display name starts with
//     its feature and ID, such as "LP-4 TC-14.1 ..." or "LP-2 TC-3.1, TC-3.2 ...";
//   - every ID a test's name starts with, or names with its feature, exists in that feature's spec;
//   - a case whose row, or the heading above it, says "not built" has no test. A new spec starts that way, so it can be
//     committed before its tests; take "not built" out as the tests are written.
// A test that names no ID isn't a problem, but the last line counts them.
// It reads the test classes with the JDK's own parser, so comments and other strings don't count, and neither do tests
// with a @Disabled... or @Enabled... annotation, which may not run. A display name comes from @DisplayName, from
// @ParameterizedTest(name = ...), or from the first column of a @CsvSource when that name contains {0}. Where those
// rows name IDs, only they count: a title alone doesn't show that the case still has its row. It doesn't check that a
// test tests what its case says: reviews do.
//
// Usage, in the repository root (exit code 1 if anything is wrong):
//   jshell -q scripts/check-traceability.jsh

import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import javax.tools.*;

// Stays 1 unless the check below runs to its end: jshell carries on after an error in a script.
int exitCode = 1;

// Built, but checked by something other than a test, each with what checks it.
Map<String, String> checkedElsewhere = Map.of(
        "LP-4 TC-13.2", "scripts/deploy-local.ps1 checks it at each deployment");

String idPattern = "(?:TC-\\d+\\.\\d+|P-\\d+)";
Pattern specRow = Pattern.compile("^\\|\\s*(" + idPattern + ")\\s*\\|");
Pattern specRowLike = Pattern.compile("^\\s*\\|[^|]*\\b" + idPattern + "[^|]*\\|");
Pattern anyId = Pattern.compile("\\b" + idPattern + "\\b");
Pattern nameStart = Pattern.compile("^(LP-\\d+) (" + idPattern + "(?:, " + idPattern + ")*)(?![\\w-]|\\.\\d)");
Pattern featureId = Pattern.compile("\\b(LP-\\d+) (" + idPattern + ")(?![\\w-]|\\.\\d)");
// The classes Surefire runs by default; it silently skips a test in any other class.
Pattern surefireClass = Pattern.compile("(Test.*|.*Tests?|.*TestCase)\\.java");

List<String> problems = new ArrayList<>();

// Every test case and property in the specs, and whether it is built.
Map<String, Boolean> readSpecs() throws Exception {
    Map<String, Boolean> built = new TreeMap<>();
    try (Stream<Path> folders = Files.list(Path.of("docs/specs"))) {
        for (Path folder : folders.filter(f -> f.getFileName().toString().startsWith("LP-")).sorted().toList()) {
            String feature = folder.getFileName().toString().replaceAll("^(LP-\\d+).*", "$1");
            boolean sectionBuilt = true;
            for (String line : Files.readAllLines(folder.resolve("test-cases.md"))) {
                boolean notBuilt = line.toLowerCase(Locale.ROOT).contains("not built");
                if (line.startsWith("#")) sectionBuilt = !notBuilt;
                Matcher row = specRow.matcher(line);
                if (row.find()) {
                    if (built.put(feature + " " + row.group(1), sectionBuilt && !notBuilt) != null) {
                        problems.add(feature + " " + row.group(1) + " has two rows in " + folder.getFileName());
                    }
                } else if (specRowLike.matcher(line).find()) {
                    problems.add(folder.getFileName() + ": write only the ID in the first column: " + line.strip());
                }
            }
        }
    }
    return built;
}

// The text of a string, text block or concatenation of them; "" for anything else, such as a constant's name.
String text(Tree tree) {
    if (tree instanceof LiteralTree literal && literal.getValue() instanceof String value) return value;
    if (tree instanceof BinaryTree sum) return text(sum.getLeftOperand()) + text(sum.getRightOperand());
    if (tree instanceof ParenthesizedTree inner) return text(inner.getExpression());
    return "";
}

// The values of an annotation's argument, one for each array element; empty if the annotation doesn't set it.
List<String> values(AnnotationTree annotation, String argument) {
    for (ExpressionTree expression : annotation.getArguments()) {
        // @DisplayName("...") sets "value" without naming it.
        boolean named = expression instanceof AssignmentTree;
        String name = named ? ((AssignmentTree) expression).getVariable().toString() : "value";
        ExpressionTree value = named ? ((AssignmentTree) expression).getExpression() : expression;
        if (name.equals(argument)) {
            return value instanceof NewArrayTree array
                    ? array.getInitializers().stream().map(element -> text(element)).toList()
                    : List.of(text(value));
        }
    }
    return List.of();
}

Map<String, AnnotationTree> annotations(ModifiersTree modifiers) {
    Map<String, AnnotationTree> byName = new HashMap<>();
    for (AnnotationTree annotation : modifiers.getAnnotations()) {
        byName.put(annotation.getAnnotationType().toString().replaceAll(".*\\.", ""), annotation);
    }
    return byName;
}

List<String> titles(Map<String, AnnotationTree> annotations) {
    List<String> titles = new ArrayList<>();
    if (annotations.containsKey("DisplayName")) titles.addAll(values(annotations.get("DisplayName"), "value"));
    if (annotations.containsKey("ParameterizedTest")) titles.addAll(values(annotations.get("ParameterizedTest"), "name"));
    return titles;
}

// The @CsvSource rows whose first column is in the display name, without the quote a value with a comma starts with.
List<String> namedRows(Map<String, AnnotationTree> annotations) {
    if (!annotations.containsKey("ParameterizedTest") || !annotations.containsKey("CsvSource")) return List.of();
    if (values(annotations.get("ParameterizedTest"), "name").stream().noneMatch(name -> name.contains("{0}"))) return List.of();
    List<String> rows = new ArrayList<>(values(annotations.get("CsvSource"), "value"));
    values(annotations.get("CsvSource"), "textBlock").forEach(block ->
            block.lines().filter(line -> !line.strip().startsWith("#")).forEach(rows::add));
    return rows.stream().map(row -> row.strip().replaceFirst("^'", "")).toList();
}

boolean mayNotRun(Map<String, AnnotationTree> annotations) {
    return annotations.keySet().stream().anyMatch(name -> name.startsWith("Disabled") || name.startsWith("Enabled"));
}

// The IDs the names start with. Reports every ID the specs don't have, and every one without its feature.
Set<String> idsIn(List<String> names, String where) {
    Set<String> ids = new TreeSet<>();
    for (String name : names) {
        String rest = name.strip();
        Matcher start = nameStart.matcher(rest);
        if (start.find()) {
            for (String id : start.group(2).split(", ")) ids.add(start.group(1) + " " + id);
            rest = rest.substring(start.end());
        } else if (anyId.matcher(rest).find()) {
            problems.add(where + ": start the name with the feature and its IDs, such as \"LP-2 TC-3.1, TC-3.2 ...\": " + rest);
            continue;
        }
        Matcher later = featureId.matcher(rest);
        while (later.find()) {
            String id = later.group(1) + " " + later.group(2);
            if (!specIds.contains(id)) problems.add(where + ": the spec has no " + id);
        }
        if (anyId.matcher(featureId.matcher(rest).replaceAll("")).find()) {
            problems.add(where + ": put every ID the test covers in the list at the start, such as \"LP-2 TC-3.1, "
                    + "TC-3.2 ...\", and write the feature before any other: " + name.strip());
        }
    }
    for (String id : ids) {
        if (!specIds.contains(id)) problems.add(where + ": the spec has no " + id);
    }
    return ids;
}

void readTests(Set<String> tested, int[] methods, int[] withoutId) throws Exception {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    List<Path> files;
    try (Stream<Path> tree = Files.walk(Path.of("src/test/java"))) {
        files = tree.filter(file -> file.toString().endsWith(".java")).sorted().toList();
    }
    StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, java.nio.charset.StandardCharsets.UTF_8);
    DiagnosticCollector<JavaFileObject> errors = new DiagnosticCollector<>();
    JavacTask task = (JavacTask) compiler.getTask(null, manager, errors, null, null, manager.getJavaFileObjectsFromPaths(files));
    for (CompilationUnitTree unit : task.parse()) {
        String file = Path.of(unit.getSourceFile().toUri()).getFileName().toString();
        new TreeScanner<Void, Boolean>() {
            public Void visitClass(ClassTree type, Boolean disabled) {
                return super.visitClass(type, disabled || mayNotRun(annotations(type.getModifiers())));
            }

            public Void visitMethod(MethodTree method, Boolean disabled) {
                Map<String, AnnotationTree> annotations = annotations(method.getModifiers());
                if (!annotations.containsKey("Test") && !annotations.containsKey("ParameterizedTest")) return null;
                methods[0]++;
                String where = file + ", " + method.getName();
                if (!surefireClass.matcher(file).matches()) {
                    problems.add(where + ": Surefire doesn't run a class with this name");
                }
                Set<String> titleIds = idsIn(titles(annotations), where);
                Set<String> rowIds = idsIn(namedRows(annotations), where);
                if (!rowIds.isEmpty()) {
                    titleIds.stream().filter(id -> !rowIds.contains(id))
                            .forEach(id -> problems.add(where + ": its title names " + id + ", but none of its rows does"));
                }
                if (!disabled && !mayNotRun(annotations)) tested.addAll(rowIds.isEmpty() ? titleIds : rowIds);
                if (titleIds.isEmpty() && rowIds.isEmpty()) withoutId[0]++;
                return null;
            }
        }.scan(unit, false);
    }
    errors.getDiagnostics().forEach(error -> problems.add("can't read a test class: " + error));
}

Map<String, Boolean> specs = readSpecs();
Set<String> specIds = specs.keySet();
Set<String> tested = new TreeSet<>();
int[] methods = { 0 };
int[] withoutId = { 0 };

void check() throws Exception {
    readTests(tested, methods, withoutId);
    tested.retainAll(specIds);
    specs.forEach((id, built) -> {
        if (built && !tested.contains(id) && !checkedElsewhere.containsKey(id)) problems.add(id + " has no test");
        if (!built && tested.contains(id)) problems.add(id + " has a test: take \"not built\" out of its spec");
    });
    checkedElsewhere.forEach((id, how) -> {
        if (!specIds.contains(id)) problems.add(id + " is in this script's list, but no spec has it");
        if (tested.contains(id)) problems.add(id + " has a test now: take it out of this script's list (" + how + ")");
    });
    if (specIds.isEmpty() || methods[0] == 0) problems.add("no specs or no tests found: run this in the repository root");
    problems.forEach(problem -> System.out.println("TRACEABILITY: " + problem));
    long notBuilt = specs.values().stream().filter(built -> !built).count();
    System.out.println(specIds.size() + " test cases and properties in the specs: " + tested.size() + " with a test, "
            + notBuilt + " not built, " + checkedElsewhere.size() + " checked elsewhere. " + methods[0]
            + " test methods, " + withoutId[0] + " without an ID. Problems: " + problems.size());
    exitCode = problems.isEmpty() ? 0 : 1;
}

check();
/exit exitCode
