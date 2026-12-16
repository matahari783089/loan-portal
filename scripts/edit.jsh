// Shared edit helper for agents' scripted edits (INC-32, INC-34). Replaces text that must occur exactly once, keeps
// the file's line endings (LF or CRLF), and refuses to write a Java file whose class body has a line that lost its
// tab indent, the mistake a Java text block makes when its closing """ ends a line of code.
//
// Usage, from a jshell script run in the repository root:
//   /open scripts/edit.jsh
//   run("src/main/java/.../Foo.java", new String[][] {
//       { "old text", "new text" },
//   });
// Each old text must occur exactly once when its edit is applied; otherwise nothing is written.

import java.nio.file.*;

void run(String file, String[][] edits) throws Exception {
    Path path = Path.of(file);
    String text = Files.readString(path);
    boolean crlf = text.contains("\r\n");
    text = text.replace("\r\n", "\n");
    for (String[] edit : edits) {
        int first = text.indexOf(edit[0]);
        if (first < 0 || first != text.lastIndexOf(edit[0])) {
            throw new RuntimeException(file + " not unique: " + edit[0].substring(0, Math.min(60, edit[0].length())));
        }
        text = text.replace(edit[0], edit[1]);
    }
    if (file.endsWith(".java")) {
        checkIndent(file, text);
    }
    Files.writeString(path, crlf ? text.replace("\n", "\r\n") : text);
    System.out.println("done " + file);
}

// Fails if a line after the top-level type declaration doesn't start with a tab or the closing brace, or if no
// declaration is found, so the check never passes by not running. Text uses \n line endings.
void checkIndent(String file, String text) {
    boolean body = false;
    int number = 0;
    for (String line : text.split("\n", -1)) {
        number++;
        if (!body) {
            body = line.matches("^(@\\w+(\\(.*\\))? )*((public|protected|abstract|final|static|sealed|non-sealed|strictfp) )*"
                    + "(class|interface|@interface|record|enum) .*");
            continue;
        }
        if (!line.isEmpty() && !line.startsWith("\t") && !line.startsWith("}")) {
            throw new RuntimeException(file + ":" + number + " lost its indent: " + line);
        }
    }
    if (!body) {
        throw new RuntimeException(file + ": no top-level type declaration found, so the indent check can't run");
    }
}
