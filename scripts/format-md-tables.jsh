// Formats every Markdown table in the given files the way IntelliJ's Markdown formatter does: cells padded so each
// column lines up, and a separator row of dashes the full column width. Tables inside ``` fences are left alone.
// A pipe inside `code` or escaped as \| is not a column break. Line endings (LF or CRLF) are kept.
//
// Usage (one or more files, separated by ;):
//   jshell -q -R-Dfiles="docs/architecture.md;docs/backlog.md" scripts/format-md-tables.jsh

import java.nio.file.*;
import java.util.*;

List<String> cells(String line) {
    String t = line.trim().substring(1);
    if (t.endsWith("|") && !t.endsWith("\\|")) t = t.substring(0, t.length() - 1);
    List<String> out = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean code = false;
    for (int i = 0; i < t.length(); i++) {
        char c = t.charAt(i);
        if (c == '`') code = !code;
        if (c == '\\' && i + 1 < t.length() && t.charAt(i + 1) == '|') { cell.append("\\|"); i++; continue; }
        if (c == '|' && !code) { out.add(cell.toString().trim()); cell.setLength(0); }
        else cell.append(c);
    }
    out.add(cell.toString().trim());
    return out;
}

boolean isSeparator(List<String> row) {
    for (String s : row) if (!s.matches(":?-+:?")) return false;
    return true;
}

String format(List<String> lines) {
    List<List<String>> rows = new ArrayList<>();
    for (String line : lines) rows.add(cells(line));
    int columns = 0;
    for (var row : rows) columns = Math.max(columns, row.size());
    for (var row : rows) while (row.size() < columns) row.add("");
    int separator = -1;
    int[] width = new int[columns];
    Arrays.fill(width, 1);
    for (int i = 0; i < rows.size(); i++) {
        if (separator < 0 && isSeparator(rows.get(i))) { separator = i; continue; }
        for (int j = 0; j < columns; j++) width[j] = Math.max(width[j], rows.get(i).get(j).length());
    }
    boolean[] right = new boolean[columns];
    if (separator >= 0) {
        for (int j = 0; j < columns; j++) {
            String s = rows.get(separator).get(j);
            right[j] = s.endsWith(":") && !s.startsWith(":");
        }
    }
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < rows.size(); i++) {
        StringBuilder line = new StringBuilder("|");
        for (int j = 0; j < columns; j++) {
            String s = rows.get(i).get(j);
            if (i == separator) {
                line.append(s.startsWith(":") ? ":" : "-").append("-".repeat(width[j]))
                    .append(s.endsWith(":") ? ":" : "-").append("|");
            } else {
                String pad = " ".repeat(width[j] - s.length());
                line.append(" ").append(right[j] ? pad + s : s + pad).append(" |");
            }
        }
        out.append(line).append("\n");
    }
    return out.toString();
}

for (String file : System.getProperty("files", "").split(";")) {
    if (file.isBlank()) continue;
    Path path = Path.of(file.trim());
    String source = Files.readString(path);
    boolean crlf = source.contains("\r\n");
    String[] lines = source.replace("\r\n", "\n").split("\n", -1);
    StringBuilder out = new StringBuilder();
    boolean fence = false;
    for (int i = 0; i < lines.length; i++) {
        String line = lines[i];
        if (line.trim().startsWith("```")) fence = !fence;
        if (!fence && line.trim().startsWith("|")) {
            List<String> table = new ArrayList<>();
            while (i < lines.length && lines[i].trim().startsWith("|")) table.add(lines[i++]);
            i--;
            out.append(format(table));
        } else {
            out.append(line);
            if (i < lines.length - 1) out.append("\n");
        }
    }
    String result = crlf ? out.toString().replace("\n", "\r\n") : out.toString();
    if (result.equals(source)) System.out.println("unchanged " + file);
    else { Files.writeString(path, result); System.out.println("formatted " + file); }
}

/exit
