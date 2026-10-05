import java.io.*;
import java.util.*;

/**
 * CallMapperWeb -- zero-dependency Java call-graph visualizer.
 *
 * Usage:
 *   javac CallMapperWeb.java
 *   java  CallMapperWeb [folder]
 *
 * Generates callmap.html + callmap.csv, opens in browser.
 *
 * No external libraries. Ships as a single .java file.
 * Hand-rolled tokenizer + structural parser tracks:
 *   - Method declarations (with file:line)
 *   - Method calls (with call-site file:line)
 *   - Field reads vs writes (with access-site file:line)
 *   - Constructors, lambdas, anonymous classes, generics
 *   - Local vars vs fields (proper scope tracking)
 *   - Package + class hierarchy (extends/implements)
 *   - Method complexity (cyclomatic + LOC)
 */
public class CallMapperWeb {

    // ----------- Data model -----------

    static final int T_IDENT = 1, T_PUNCT = 2, T_NUM = 3, T_STRING = 4;

    static class Tok {
        int kind; String text; int line;
        Tok(int k, String t, int l) { kind = k; text = t; line = l; }
    }

    static class Site {
        String target; int line;
        Site(String t, int l) { target = t; line = l; }
    }

    static class MethodInfo {
        String sig, className, file;
        int line, endLine, loc, complexity = 1;
        List<Site> calls = new ArrayList<Site>();
        List<Site> reads = new ArrayList<Site>();
        List<Site> writes = new ArrayList<Site>();
        Set<String> callTargets = new TreeSet<String>();
        Set<String> readTargets = new TreeSet<String>();
        Set<String> writeTargets = new TreeSet<String>();
        List<String> paramNames = new ArrayList<String>();
        List<String> paramTypes = new ArrayList<String>();
        List<String> localNames = new ArrayList<String>();
        List<String> localTypes = new ArrayList<String>();
    }

    static final Map<String, MethodInfo> methods = new LinkedHashMap<String, MethodInfo>();
    static final Map<String, Set<String>> calledBy = new LinkedHashMap<String, Set<String>>();
    static final Set<String> fieldNodes = new TreeSet<String>();
    static final Map<String, String> fieldFile = new LinkedHashMap<String, String>();
    static final Map<String, Integer> fieldLine = new LinkedHashMap<String, Integer>();
    static final Map<String, String> classPackage = new LinkedHashMap<String, String>();
    static final Map<String, String> classFile = new LinkedHashMap<String, String>();
    static final Map<String, String> superOf = new LinkedHashMap<String, String>();
    static final Map<String, Set<String>> interfacesOf = new LinkedHashMap<String, Set<String>>();
    static final List<String> scannedFiles = new ArrayList<String>();
    static int fileErrors = 0;

    static final Set<String> JAVA_KEYWORDS = new HashSet<String>(Arrays.asList(
        "abstract","assert","boolean","break","byte","case","catch","char",
        "class","const","continue","default","do","double","else","enum",
        "extends","final","finally","float","for","goto","if","implements",
        "import","instanceof","int","interface","long","native","new","package",
        "private","protected","public","return","short","static","strictfp",
        "super","switch","synchronized","this","throw","throws","transient",
        "try","void","volatile","while","true","false","null","var","yield",
        "record","sealed","permits"
    ));

    static final Set<String> MODIFIERS = new HashSet<String>(Arrays.asList(
        "public","private","protected","static","final","abstract",
        "synchronized","native","transient","volatile","default",
        "strictfp","sealed"
    ));

    // ----------- Main -----------

    public static void main(String[] args) throws Exception {
        File root = args.length > 0 ? new File(args[0]) : new File(".");
        root = root.getCanonicalFile();

        System.out.println("CallMapperWeb (zero-dependency parser)");
        System.out.println("Scanning: " + root.getPath());

        List<File> javaFiles = new ArrayList<File>();
        collectJavaFiles(root, javaFiles);
        Collections.sort(javaFiles, new Comparator<File>() {
            public int compare(File a, File b) { return a.getPath().compareTo(b.getPath()); }
        });
        System.out.println("Found " + javaFiles.size() + " .java file(s)");

        for (File f : javaFiles) {
            try {
                String rel = rel(root, f);
                String src = readFile(f);
                new Parser(src, rel).parse();
                scannedFiles.add(rel);
            } catch (Exception e) {
                System.out.println("  SKIP " + f.getName() + " (" + e.getMessage() + ")");
                fileErrors++;
            }
        }

        // Reverse index
        for (MethodInfo m : methods.values()) {
            for (String t : m.callTargets) {
                Set<String> s = calledBy.get(t);
                if (s == null) { s = new TreeSet<String>(); calledBy.put(t, s); }
                s.add(m.sig);
            }
        }

        int edgeCount = 0;
        for (MethodInfo m : methods.values()) edgeCount += m.callTargets.size();
        Set<String> classSet = new HashSet<String>();
        for (String m : methods.keySet()) {
            int dot = m.indexOf('.');
            if (dot > 0) classSet.add(m.substring(0, dot));
        }

        System.out.println("Result: " + methods.size() + " methods, " + edgeCount
            + " call edges, " + fieldNodes.size() + " fields, " + classSet.size() + " classes");
        if (fileErrors > 0) System.out.println("Skipped " + fileErrors + " file(s)");
        System.out.println();
        System.out.println("Features:");
        System.out.println("  + Zero dependencies -- single .java file");
        System.out.println("  + Citations: file:line for every method/call/field access");
        System.out.println("  + Path finding + impact analysis (in browser)");
        System.out.println("  + Dead code detector + package grouping");
        System.out.println("  + Method complexity metrics");
        System.out.println();

        rootAbsPath = root.getPath();

        String projectName = root.getName();
        if (projectName == null || projectName.length() == 0) projectName = "project";

        File csvOut = new File(root, "callmap.csv");
        saveCsv(csvOut);
        System.out.println("CSV:  " + csvOut.getPath());

        File htmlOut = new File(root, "callmap.html");
        generateHtml(htmlOut, projectName);
        System.out.println("HTML: " + htmlOut.getPath());

        openBrowser(htmlOut);
    }

    // ----------- File helpers -----------

    static void collectJavaFiles(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (c.isDirectory()) collectJavaFiles(c, out);
            else if (c.getName().endsWith(".java") && !c.getName().equals("CallMapperWeb.java")
                    && !c.getName().equals("DecodeJar.java")) {
                out.add(c);
            }
        }
    }

    static String rel(File root, File f) {
        String rp = root.getPath(), fp = f.getPath();
        if (fp.startsWith(rp)) {
            String s = fp.substring(rp.length());
            if (s.startsWith(File.separator)) s = s.substring(1);
            return s.replace(File.separatorChar, '/');
        }
        return fp.replace(File.separatorChar, '/');
    }

    static String readFile(File f) throws IOException {
        StringBuilder sb = new StringBuilder();
        Reader r = new InputStreamReader(new FileInputStream(f), "UTF-8");
        try {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        } finally { r.close(); }
        return sb.toString();
    }

    // ----------- Tokenizer -----------

    static List<Tok> tokenize(String src) {
        List<Tok> out = new ArrayList<Tok>();
        int i = 0, n = src.length(), line = 1;
        while (i < n) {
            char c = src.charAt(i);
            if (c == '\n') { line++; i++; continue; }
            if (c == '\r' || c == ' ' || c == '\t' || c == '\f') { i++; continue; }

            // Line comment
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
                continue;
            }
            // Block comment
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) {
                    if (src.charAt(i) == '\n') line++;
                    i++;
                }
                if (i + 1 < n) i += 2;
                continue;
            }
            // Text block """..."""
            if (c == '"' && i + 2 < n && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"') {
                int sl = line; i += 3;
                while (i + 2 < n && !(src.charAt(i) == '"' && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"')) {
                    if (src.charAt(i) == '\n') line++;
                    if (src.charAt(i) == '\\' && i + 1 < n) { i++; if (i < n && src.charAt(i) == '\n') line++; }
                    i++;
                }
                if (i + 2 < n) i += 3;
                out.add(new Tok(T_STRING, "\"\"\"...\"\"\"", sl));
                continue;
            }
            // String literal
            if (c == '"') {
                int sl = line; i++;
                while (i < n && src.charAt(i) != '"' && src.charAt(i) != '\n') {
                    if (src.charAt(i) == '\\' && i + 1 < n) i++;
                    i++;
                }
                if (i < n && src.charAt(i) == '"') i++;
                out.add(new Tok(T_STRING, "\"..\"", sl));
                continue;
            }
            // Char literal
            if (c == '\'') {
                int sl = line; i++;
                while (i < n && src.charAt(i) != '\'' && src.charAt(i) != '\n') {
                    if (src.charAt(i) == '\\' && i + 1 < n) i++;
                    i++;
                }
                if (i < n && src.charAt(i) == '\'') i++;
                out.add(new Tok(T_STRING, "'..'", sl));
                continue;
            }
            // Identifier / keyword
            if (Character.isJavaIdentifierStart(c)) {
                int s = i;
                while (i < n && Character.isJavaIdentifierPart(src.charAt(i))) i++;
                out.add(new Tok(T_IDENT, src.substring(s, i), line));
                continue;
            }
            // Number
            if (Character.isDigit(c)) {
                int s = i;
                while (i < n) {
                    char x = src.charAt(i);
                    if (Character.isLetterOrDigit(x) || x == '.' || x == '_') i++;
                    else break;
                }
                out.add(new Tok(T_NUM, src.substring(s, i), line));
                continue;
            }
            // Multi-char operators
            if (i + 2 < n) {
                String three = src.substring(i, i + 3);
                if (three.equals("...") || three.equals(">>>") || three.equals("<<=")
                    || three.equals(">>=")) {
                    out.add(new Tok(T_PUNCT, three, line));
                    i += 3; continue;
                }
            }
            if (i + 1 < n) {
                String two = src.substring(i, i + 2);
                if (two.equals("==") || two.equals("!=") || two.equals("<=") || two.equals(">=")
                    || two.equals("&&") || two.equals("||") || two.equals("++") || two.equals("--")
                    || two.equals("+=") || two.equals("-=") || two.equals("*=") || two.equals("/=")
                    || two.equals("%=") || two.equals("&=") || two.equals("|=") || two.equals("^=")
                    || two.equals("<<") || two.equals(">>") || two.equals("->") || two.equals("::")) {
                    out.add(new Tok(T_PUNCT, two, line));
                    i += 2; continue;
                }
            }
            out.add(new Tok(T_PUNCT, String.valueOf(c), line));
            i++;
        }
        return out;
    }

    // ----------- Parser -----------

    static MethodInfo getOrCreate(String sig) {
        MethodInfo mi = methods.get(sig);
        if (mi == null) {
            mi = new MethodInfo();
            mi.sig = sig;
            int dot = sig.indexOf('.');
            mi.className = dot > 0 ? sig.substring(0, dot) : "?";
            methods.put(sig, mi);
        }
        return mi;
    }

    static class Parser {
        final List<Tok> toks;
        int p;
        final String file;
        String pkg = "";
        Deque<String> classes = new ArrayDeque<String>();
        Deque<Set<String>> classFields = new ArrayDeque<Set<String>>();
        int anonCounter = 0;

        Parser(String src, String rel) {
            this.toks = tokenize(src);
            this.file = rel;
        }

        Tok cur() { return p < toks.size() ? toks.get(p) : null; }
        Tok peek(int off) { int q = p + off; return q >= 0 && q < toks.size() ? toks.get(q) : null; }
        boolean isText(int off, String s) { Tok t = peek(off); return t != null && s.equals(t.text); }
        boolean atEnd() { return p >= toks.size(); }

        void parse() {
            p = 0;
            while (!atEnd()) {
                Tok t = cur();
                if (t.kind == T_IDENT) {
                    if ("package".equals(t.text)) { parsePackage(); continue; }
                    if ("import".equals(t.text)) { skipTo(";"); continue; }
                    if (isClassKind(t.text)) { parseClass(); continue; }
                }
                if ("@".equals(t.text)) { skipAnnotation(); continue; }
                p++;
            }
        }

        boolean isClassKind(String s) {
            return "class".equals(s) || "interface".equals(s) || "enum".equals(s) || "record".equals(s);
        }

        void parsePackage() {
            p++;
            StringBuilder sb = new StringBuilder();
            while (!atEnd() && !";".equals(cur().text)) {
                if (cur().kind == T_IDENT || ".".equals(cur().text)) sb.append(cur().text);
                p++;
            }
            pkg = sb.toString();
            if (!atEnd()) p++;
        }

        void skipTo(String s) {
            while (!atEnd() && !s.equals(cur().text)) p++;
            if (!atEnd()) p++;
        }

        void skipAnnotation() {
            p++; // '@'
            // Read qualified name
            while (!atEnd() && cur().kind == T_IDENT) {
                p++;
                if (!atEnd() && ".".equals(cur().text)) { p++; }
                else break;
            }
            if (!atEnd() && "(".equals(cur().text)) skipMatched('(', ')');
        }

        void skipMatched(char open, char close) {
            if (atEnd() || cur().text.length() != 1 || cur().text.charAt(0) != open) return;
            int depth = 0;
            while (!atEnd()) {
                String t = cur().text;
                if (t.length() == 1) {
                    if (t.charAt(0) == open) depth++;
                    else if (t.charAt(0) == close) { depth--; if (depth == 0) { p++; return; } }
                }
                p++;
            }
        }

        void skipGenerics() {
            if (atEnd() || !"<".equals(cur().text)) return;
            int depth = 0;
            while (!atEnd()) {
                String t = cur().text;
                if ("<".equals(t)) depth++;
                else if (">".equals(t)) { depth--; p++; if (depth == 0) return; continue; }
                else if (">>".equals(t)) { depth -= 2; p++; if (depth <= 0) return; continue; }
                else if (">>>".equals(t)) { depth -= 3; p++; if (depth <= 0) return; continue; }
                p++;
            }
        }

        String readType() {
            // Reads a Java type expression, returns rough string. Handles: qualified names,
            // generics, arrays, varargs (as trailing ...).
            if (atEnd() || cur().kind != T_IDENT) return null;
            StringBuilder sb = new StringBuilder(cur().text);
            p++;
            while (!atEnd() && ".".equals(cur().text) && peek(1) != null && peek(1).kind == T_IDENT) {
                sb.append('.'); p++;
                sb.append(cur().text); p++;
            }
            if (!atEnd() && "<".equals(cur().text)) skipGenerics();
            // Array brackets
            while (!atEnd() && "[".equals(cur().text) && isText(1, "]")) { p += 2; }
            // Varargs
            if (!atEnd() && "...".equals(cur().text)) { sb.append("..."); p++; }
            return sb.toString();
        }

        void parseClass() {
            p++; // consume 'class' etc
            if (atEnd() || cur().kind != T_IDENT) return;
            String name = cur().text;
            p++;

            classes.push(name);
            classFields.push(new HashSet<String>());
            classFile.put(name, file);
            classPackage.put(name, pkg);

            // Skip generic type params
            if (!atEnd() && "<".equals(cur().text)) skipGenerics();

            while (!atEnd() && !"{".equals(cur().text) && !";".equals(cur().text)) {
                Tok t = cur();
                if (t.kind == T_IDENT && "extends".equals(t.text)) {
                    p++;
                    if (!atEnd() && cur().kind == T_IDENT) {
                        superOf.put(name, cur().text);
                        p++;
                        if (!atEnd() && "<".equals(cur().text)) skipGenerics();
                    }
                    continue;
                }
                if (t.kind == T_IDENT && ("implements".equals(t.text) || "permits".equals(t.text))) {
                    p++;
                    Set<String> ifs = new LinkedHashSet<String>();
                    while (!atEnd() && !"{".equals(cur().text) && !"extends".equals(cur().text)) {
                        if (cur().kind == T_IDENT) ifs.add(cur().text);
                        p++;
                        if (!atEnd() && "<".equals(cur().text)) skipGenerics();
                    }
                    if ("implements".equals(t.text)) interfacesOf.put(name, ifs);
                    continue;
                }
                p++;
            }

            if (!atEnd() && ";".equals(cur().text)) { p++; classes.pop(); classFields.pop(); return; }
            if (!atEnd() && "{".equals(cur().text)) p++;

            parseClassBody();

            classes.pop();
            classFields.pop();
        }

        void parseClassBody() {
            while (!atEnd()) {
                Tok t = cur();
                if ("}".equals(t.text)) { p++; return; }
                if (";".equals(t.text)) { p++; continue; }

                // Nested class?
                int saved = p;
                skipModifiersAndAnnotations();
                if (!atEnd() && cur().kind == T_IDENT && isClassKind(cur().text)) {
                    parseClass();
                    continue;
                }
                p = saved;

                parseMember();
            }
        }

        void skipModifiersAndAnnotations() {
            while (!atEnd()) {
                Tok t = cur();
                if ("@".equals(t.text)) { skipAnnotation(); continue; }
                if (t.kind == T_IDENT && MODIFIERS.contains(t.text)) { p++; continue; }
                break;
            }
        }

        void parseMember() {
            int startPos = p;
            int startLine = cur().line;

            skipModifiersAndAnnotations();

            // Static/instance initializer
            if (!atEnd() && "{".equals(cur().text)) {
                String cls = classes.peek();
                String sig = cls + ".<clinit>";
                MethodInfo mi = getOrCreate(sig);
                if (mi.file == null) { mi.file = file; mi.line = startLine; }
                p++;
                parseMethodBody(mi, new HashSet<String>());
                return;
            }

            // Method-level generic type params <T>
            if (!atEnd() && "<".equals(cur().text)) skipGenerics();

            // Enum constant (only makes sense in enum; treat as field-like)
            // Actually enum constants can have (args) and { body }. Handle minimally.

            // Look ahead: try to parse (Type) Name (params)  or  (Type) Name = / ;
            int typeStart = p;
            String type = readType();
            int afterType = p;

            // If next is IDENT + '(' -> method
            if (!atEnd() && cur().kind == T_IDENT && !JAVA_KEYWORDS.contains(cur().text)) {
                String name = cur().text;
                int nameLine = cur().line;
                if (isText(1, "(")) {
                    p++; // consume name
                    parseMethodOrCtor(name, startLine);
                    return;
                }
                // Field: (Type) IDENT (= | ; | , | [)
                if (isText(1, "=") || isText(1, ";") || isText(1, ",") || isText(1, "[")) {
                    p++; // consume name
                    parseFieldDecl(name, nameLine);
                    return;
                }
            }

            // Constructor: no type parsed, name matches class, next '('
            p = typeStart;
            if (!atEnd() && cur().kind == T_IDENT && classes.peek().equals(cur().text) && isText(1, "(")) {
                p++;
                parseMethodOrCtor("<init>", startLine);
                return;
            }

            // Enum constant: IDENT [ ( args ) ] [ { body } ] [ , | ; ]
            p = typeStart;
            if (!atEnd() && cur().kind == T_IDENT && !JAVA_KEYWORDS.contains(cur().text)) {
                int savedEC = p;
                String name = cur().text;
                int nameLine = cur().line;
                p++;
                if (!atEnd() && "(".equals(cur().text)) {
                    // Enum constant with args
                    skipMatched('(', ')');
                    if (!atEnd() && "{".equals(cur().text)) skipMatched('{', '}');
                    if (!atEnd() && (",".equals(cur().text) || ";".equals(cur().text))) { p++; }
                    // Treat as class-level field (enum constant)
                    addField(classes.peek(), name, nameLine);
                    return;
                }
                if (!atEnd() && (",".equals(cur().text) || ";".equals(cur().text))) {
                    p++;
                    addField(classes.peek(), name, nameLine);
                    return;
                }
                p = savedEC;
            }

            // Give up on this token
            p = startPos + 1;
        }

        void addField(String cls, String name, int line) {
            classFields.peek().add(name);
            String id = cls + "." + name;
            fieldNodes.add(id);
            if (!fieldFile.containsKey(id)) {
                fieldFile.put(id, file);
                fieldLine.put(id, line);
            }
        }

        void parseFieldDecl(String firstName, int firstLine) {
            String cls = classes.peek();
            addField(cls, firstName, firstLine);

            while (!atEnd() && !";".equals(cur().text)) {
                Tok t = cur();
                if ("=".equals(t.text)) {
                    p++;
                    // Skip initializer expression
                    while (!atEnd() && !";".equals(cur().text) && !",".equals(cur().text)) {
                        String tx = cur().text;
                        if ("(".equals(tx)) skipMatched('(', ')');
                        else if ("{".equals(tx)) skipMatched('{', '}');
                        else if ("[".equals(tx)) skipMatched('[', ']');
                        else p++;
                    }
                    continue;
                }
                if (",".equals(t.text)) {
                    p++;
                    if (!atEnd() && cur().kind == T_IDENT) {
                        addField(cls, cur().text, cur().line);
                        p++;
                        while (!atEnd() && "[".equals(cur().text) && isText(1, "]")) p += 2;
                    }
                    continue;
                }
                p++;
            }
            if (!atEnd()) p++;
        }

        void parseMethodOrCtor(String name, int declLine) {
            String cls = classes.peek();
            List<String> paramTypes = new ArrayList<String>();
            List<String> paramNames = new ArrayList<String>();

            if (atEnd() || !"(".equals(cur().text)) return;
            p++; // '('

            while (!atEnd() && !")".equals(cur().text)) {
                while (!atEnd() && "@".equals(cur().text)) skipAnnotation();
                while (!atEnd() && "final".equals(cur().text)) p++;

                String t = readType();
                if (t == null) { p++; continue; }

                // Varargs might be captured as trailing ... in readType -- handled
                if (!atEnd() && cur().kind == T_IDENT && !JAVA_KEYWORDS.contains(cur().text)) {
                    paramNames.add(cur().text);
                    paramTypes.add(shortenType(t));
                    p++;
                    while (!atEnd() && "[".equals(cur().text) && isText(1, "]")) p += 2;
                }
                if (!atEnd() && ",".equals(cur().text)) p++;
            }
            if (!atEnd()) p++; // ')'

            if (!atEnd() && "throws".equals(cur().text)) {
                while (!atEnd() && !"{".equals(cur().text) && !";".equals(cur().text)) p++;
            }

            String sig = cls + "." + name + "(" + join(paramTypes, ",") + ")";

            if (!atEnd() && ";".equals(cur().text)) {
                MethodInfo mi = getOrCreate(sig);
                if (mi.file == null) { mi.file = file; mi.line = declLine; mi.endLine = declLine; mi.loc = 1; }
                p++;
                return;
            }
            if (!atEnd() && "{".equals(cur().text)) {
                MethodInfo mi = getOrCreate(sig);
                if (mi.file == null) { mi.file = file; mi.line = declLine; }
                if (mi.paramNames.isEmpty()) { mi.paramNames = paramNames; mi.paramTypes = paramTypes; }
                p++;
                Set<String> lv = new HashSet<String>(paramNames);
                parseMethodBody(mi, lv);
                return;
            }
        }

        static String shortenType(String s) {
            // Take last dotted segment (drop package qualifier)
            int dot = s.lastIndexOf('.');
            String base = dot >= 0 ? s.substring(dot + 1) : s;
            // Strip trailing ...
            if (base.endsWith("...")) base = base.substring(0, base.length() - 3) + "...";
            return base;
        }

        static String join(List<String> l, String sep) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) sb.append(sep);
                sb.append(l.get(i));
            }
            return sb.toString();
        }

        void parseMethodBody(MethodInfo mi, Set<String> paramVars) {
            // We're just past the opening '{'
            String cls = mi.className;
            Set<String> fieldSet = classFields.peek();
            Deque<Set<String>> scopes = new ArrayDeque<Set<String>>();
            scopes.push(new HashSet<String>(paramVars));

            int depth = 1;
            int lastLine = mi.line;
            boolean stmtStart = true; // true right after ; { }

            while (!atEnd() && depth > 0) {
                Tok t = cur();
                lastLine = t.line;
                String tx = t.text;

                if ("{".equals(tx)) {
                    depth++;
                    scopes.push(new HashSet<String>());
                    p++; stmtStart = true;
                    continue;
                }
                if ("}".equals(tx)) {
                    depth--;
                    if (scopes.size() > 1) scopes.pop();
                    p++; stmtStart = true;
                    continue;
                }
                if (";".equals(tx)) { p++; stmtStart = true; continue; }

                // Cyclomatic complexity operators
                if ("&&".equals(tx) || "||".equals(tx) || "?".equals(tx)) mi.complexity++;

                // Lambda: NAME -> or (a,b) ->
                if ("->".equals(tx)) {
                    // Look backward for lambda params
                    if (p > 0) {
                        Tok pv = toks.get(p - 1);
                        if (pv.kind == T_IDENT && !JAVA_KEYWORDS.contains(pv.text)) {
                            scopes.peek().add(pv.text);
                        }
                        // If prev is ')' -- scan backward for names in tuple
                        if (")".equals(pv.text)) {
                            int q = p - 2, pd = 1;
                            while (q >= 0 && pd > 0) {
                                String tq = toks.get(q).text;
                                if (")".equals(tq)) pd++;
                                else if ("(".equals(tq)) pd--;
                                if (pd == 0) break;
                                if (toks.get(q).kind == T_IDENT && !JAVA_KEYWORDS.contains(toks.get(q).text)) {
                                    // Might be a type or name; treat all as potential vars
                                    scopes.peek().add(toks.get(q).text);
                                }
                                q--;
                            }
                        }
                    }
                    p++; stmtStart = false; continue;
                }

                if (t.kind == T_IDENT) {
                    String kw = t.text;

                    // Control keywords with cyclomatic increment
                    if ("if".equals(kw) || "while".equals(kw) || "case".equals(kw)) {
                        mi.complexity++;
                    }

                    // for ( ... )
                    if ("for".equals(kw) && isText(1, "(")) {
                        mi.complexity++;
                        p += 2; // 'for' '('
                        int saved = p;
                        String tp = readType();
                        if (tp != null && !atEnd() && cur().kind == T_IDENT
                                && !JAVA_KEYWORDS.contains(cur().text)) {
                            String vn = cur().text;
                            scopes.peek().add(vn);
                            mi.localNames.add(vn); mi.localTypes.add(shortenType(tp));
                            p++;
                            // Continue parsing the rest of for (: or ; expressions)
                        } else {
                            p = saved;
                        }
                        stmtStart = false;
                        continue;
                    }

                    // catch ( TYPE (| TYPE)* NAME )
                    if ("catch".equals(kw) && isText(1, "(")) {
                        mi.complexity++;
                        p += 2;
                        String ctype = readType();
                        while (!atEnd() && "|".equals(cur().text)) { p++; readType(); }
                        if (!atEnd() && cur().kind == T_IDENT && !JAVA_KEYWORDS.contains(cur().text)) {
                            scopes.peek().add(cur().text);
                            if (ctype != null) { mi.localNames.add(cur().text); mi.localTypes.add(shortenType(ctype)); }
                            p++;
                        }
                        stmtStart = false;
                        continue;
                    }

                    // try ( RESOURCES )
                    if ("try".equals(kw) && isText(1, "(")) {
                        p += 2;
                        while (!atEnd() && !")".equals(cur().text)) {
                            String rtype = readType();
                            if (!atEnd() && cur().kind == T_IDENT && !JAVA_KEYWORDS.contains(cur().text)) {
                                scopes.peek().add(cur().text);
                                if (rtype != null) { mi.localNames.add(cur().text); mi.localTypes.add(shortenType(rtype)); }
                                p++;
                            }
                            while (!atEnd() && !";".equals(cur().text) && !")".equals(cur().text)) {
                                String tt = cur().text;
                                if ("(".equals(tt)) skipMatched('(', ')');
                                else if ("{".equals(tt)) skipMatched('{', '}');
                                else if ("[".equals(tt)) skipMatched('[', ']');
                                else p++;
                            }
                            if (!atEnd() && ";".equals(cur().text)) p++;
                        }
                        if (!atEnd()) p++;
                        stmtStart = false;
                        continue;
                    }

                    // new Type( ...) -- object creation
                    if ("new".equals(kw)) {
                        p++;
                        // Type may be qualified; take last segment
                        String tp = readType();
                        if (tp != null) {
                            String typeName = tp;
                            int dot = typeName.lastIndexOf('.');
                            if (dot >= 0) typeName = typeName.substring(dot + 1);
                            // Strip trailing [] and ...
                            while (typeName.endsWith("[]")) typeName = typeName.substring(0, typeName.length() - 2);
                            if (!atEnd() && "(".equals(cur().text)) {
                                mi.calls.add(new Site(typeName + ".<init>", t.line));
                                mi.callTargets.add(typeName + ".<init>");
                                // Enter args
                                p++;
                                continue;
                            }
                            if (!atEnd() && "[".equals(cur().text)) {
                                // Array creation -- skip
                                continue;
                            }
                            if (!atEnd() && "{".equals(cur().text)) {
                                // Array init after type
                                continue;
                            }
                        }
                        continue;
                    }

                    // Method call: IDENT (
                    if (isText(1, "(") && !JAVA_KEYWORDS.contains(kw)) {
                        // Determine scope
                        String callee;
                        Tok prev = p > 0 ? toks.get(p - 1) : null;
                        if (prev != null && ".".equals(prev.text)) {
                            // Scope before the dot
                            int q = p - 2;
                            if (q >= 0) {
                                Tok sc = toks.get(q);
                                if (sc.kind == T_IDENT) {
                                    String scName = sc.text;
                                    if ("this".equals(scName)) callee = cls + "." + kw;
                                    else if ("super".equals(scName)) callee = "super." + kw;
                                    else callee = scName + "." + kw;
                                } else if (")".equals(sc.text)) {
                                    callee = "?." + kw;
                                } else {
                                    callee = "?." + kw;
                                }
                            } else callee = "?." + kw;
                        } else if (prev != null && "::".equals(prev.text)) {
                            callee = null; // skip
                        } else {
                            callee = cls + "." + kw;
                        }
                        if (callee != null) {
                            mi.calls.add(new Site(callee, t.line));
                            mi.callTargets.add(callee);
                        }
                        p++; stmtStart = false; continue;
                    }

                    // Method reference: X::name  (add as call)
                    if (isText(1, "::") && !JAVA_KEYWORDS.contains(kw)) {
                        Tok next2 = peek(2);
                        if (next2 != null && next2.kind == T_IDENT) {
                            String scName = kw;
                            String mname = next2.text;
                            String ref = ("this".equals(scName) ? cls : scName) + "." + mname;
                            mi.calls.add(new Site(ref, t.line));
                            mi.callTargets.add(ref);
                            p += 3;
                            stmtStart = false;
                            continue;
                        }
                    }

                    // this.NAME
                    if ("this".equals(kw) && isText(1, ".") && peek(2) != null && peek(2).kind == T_IDENT) {
                        Tok nameTok = peek(2);
                        String fname = nameTok.text;
                        // If followed by (, it's a method call -- handled above (this scope)
                        // But we need to trigger the method-call branch. Let's handle explicitly:
                        if (isText(3, "(")) {
                            String callee = cls + "." + fname;
                            mi.calls.add(new Site(callee, t.line));
                            mi.callTargets.add(callee);
                            p += 4; // this . name (
                            stmtStart = false;
                            continue;
                        }
                        // Otherwise, field access
                        String fieldId = cls + "." + fname;
                        boolean write = false;
                        Tok after = peek(3);
                        if (after != null) {
                            if (isAssignOp(after.text) || "++".equals(after.text) || "--".equals(after.text))
                                write = true;
                        }
                        // Prefix ++/-- (before 'this' -- unusual)
                        if (write) {
                            mi.writes.add(new Site(fieldId, t.line));
                            mi.writeTargets.add(fieldId);
                        } else {
                            mi.reads.add(new Site(fieldId, t.line));
                            mi.readTargets.add(fieldId);
                        }
                        fieldNodes.add(fieldId);
                        p += 3; // this . name
                        stmtStart = false;
                        continue;
                    }

                    // Local variable declaration at statement start:
                    // TYPE NAME (= | ; | , | [)
                    // Only if the second token is IDENT NAME (=|;|,|[), the first was a valid type.
                    if (stmtStart && !JAVA_KEYWORDS.contains(kw)) {
                        int saved = p;
                        String tp = readType();
                        if (tp != null && !atEnd() && cur().kind == T_IDENT
                                && !JAVA_KEYWORDS.contains(cur().text)) {
                            String vn = cur().text;
                            Tok after = peek(1);
                            if (after != null && (
                                    "=".equals(after.text) || ";".equals(after.text)
                                 || ",".equals(after.text) || "[".equals(after.text))) {
                                scopes.peek().add(vn);
                                mi.localNames.add(vn); mi.localTypes.add(shortenType(tp));
                                p++;
                                stmtStart = false;
                                continue;
                            }
                        }
                        p = saved;
                    }

                    // var NAME = ...
                    if ("var".equals(kw) && stmtStart) {
                        p++;
                        if (!atEnd() && cur().kind == T_IDENT) {
                            scopes.peek().add(cur().text);
                            p++;
                        }
                        stmtStart = false;
                        continue;
                    }

                    // Bare IDENT: potential field access
                    if (!JAVA_KEYWORDS.contains(kw)) {
                        Tok prev = p > 0 ? toks.get(p - 1) : null;
                        boolean afterDot = prev != null && ".".equals(prev.text);
                        boolean beforeDot = isText(1, ".");
                        boolean isLocal = false;
                        for (Set<String> sc : scopes) if (sc.contains(kw)) { isLocal = true; break; }

                        if (!afterDot && fieldSet.contains(kw) && !isLocal) {
                            // Bare field access
                            String fid = cls + "." + kw;
                            boolean write = false;
                            Tok next = peek(1);
                            if (next != null && (isAssignOp(next.text) || "++".equals(next.text) || "--".equals(next.text)))
                                write = true;
                            if (prev != null && ("++".equals(prev.text) || "--".equals(prev.text))) write = true;
                            if (write) {
                                mi.writes.add(new Site(fid, t.line));
                                mi.writeTargets.add(fid);
                            } else {
                                mi.reads.add(new Site(fid, t.line));
                                mi.readTargets.add(fid);
                            }
                        }
                        stmtStart = false;
                        p++;
                        continue;
                    }
                }

                p++;
                stmtStart = false;
            }

            mi.endLine = lastLine;
            mi.loc = Math.max(1, mi.endLine - mi.line + 1);
        }

        boolean isAssignOp(String s) {
            return "=".equals(s) || "+=".equals(s) || "-=".equals(s) || "*=".equals(s)
                || "/=".equals(s) || "%=".equals(s) || "&=".equals(s) || "|=".equals(s)
                || "^=".equals(s) || "<<=".equals(s) || ">>=".equals(s);
        }
    }

    // ----------- CSV -----------

    static void saveCsv(File path) throws IOException {
        PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(path), "UTF-8"));
        try {
            pw.println("type,from,to,file,line");
            for (MethodInfo m : methods.values()) {
                for (Site s : m.calls)
                    pw.println("call," + csv(m.sig) + "," + csv(s.target) + "," + csv(m.file) + "," + s.line);
                for (Site s : m.reads)
                    pw.println("read," + csv(m.sig) + "," + csv(s.target) + "," + csv(m.file) + "," + s.line);
                for (Site s : m.writes)
                    pw.println("write," + csv(m.sig) + "," + csv(s.target) + "," + csv(m.file) + "," + s.line);
            }
        } finally { pw.close(); }
    }

    static String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n"))
            return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    // ----------- Browser -----------

    static void openBrowser(File file) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            String uri = file.toURI().toString();
            ProcessBuilder pb;
            if (os.contains("win")) pb = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", uri);
            else if (os.contains("mac")) pb = new ProcessBuilder("open", uri);
            else pb = new ProcessBuilder("xdg-open", uri);
            pb.start();
            System.out.println("Opening browser...");
        } catch (Exception e) {
            System.out.println("Could not open browser. Open manually: " + file);
        }
    }

    // ----------- HTML generation -----------

    static String jstr(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                       .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }

    static String hesc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** Emit methods as compact JSON: { sig: {f,l,e,loc,cx,c:[[t,l]],r:[[t,l]],w:[[t,l]]}, ... } */
    static String methodsToJson() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (MethodInfo m : methods.values()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(jstr(m.sig)).append(":{");
            sb.append("f:").append(jstr(m.file));
            sb.append(",l:").append(m.line);
            sb.append(",e:").append(m.endLine);
            sb.append(",loc:").append(m.loc);
            sb.append(",cx:").append(m.complexity);
            sb.append(",c:[");
            for (int i = 0; i < m.calls.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('[').append(jstr(m.calls.get(i).target)).append(',').append(m.calls.get(i).line).append(']');
            }
            sb.append("],r:[");
            for (int i = 0; i < m.reads.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('[').append(jstr(m.reads.get(i).target)).append(',').append(m.reads.get(i).line).append(']');
            }
            sb.append("],w:[");
            for (int i = 0; i < m.writes.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('[').append(jstr(m.writes.get(i).target)).append(',').append(m.writes.get(i).line).append(']');
            }
            sb.append("],p:[");
            for (int i = 0; i < m.paramNames.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('[').append(jstr(m.paramNames.get(i))).append(',')
                  .append(jstr(i < m.paramTypes.size() ? m.paramTypes.get(i) : "")).append(']');
            }
            sb.append("],lv:[");
            for (int i = 0; i < m.localNames.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('[').append(jstr(m.localNames.get(i))).append(',')
                  .append(jstr(i < m.localTypes.size() ? m.localTypes.get(i) : "")).append(']');
            }
            sb.append("]}");
        }
        sb.append("}");
        return sb.toString();
    }

    static String fieldsToJson() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (String fid : fieldNodes) {
            if (!first) sb.append(',');
            first = false;
            sb.append(jstr(fid)).append(":{");
            sb.append("f:").append(jstr(fieldFile.get(fid)));
            sb.append(",l:").append(fieldLine.get(fid) == null ? 0 : fieldLine.get(fid));
            sb.append("}");
        }
        sb.append("}");
        return sb.toString();
    }

    static String packagesToJson() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : classPackage.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(jstr(e.getKey())).append(':').append(jstr(e.getValue() == null ? "" : e.getValue()));
        }
        sb.append("}");
        return sb.toString();
    }

    static String filesToJson() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < scannedFiles.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(jstr(scannedFiles.get(i)));
        }
        sb.append("]");
        return sb.toString();
    }

    static String rootAbsPath = "";

    static void generateHtml(File output, String projectName) throws IOException {
        String template = buildHtml(projectName);
        String html = template
            .replace("/*__METHODS__*/", "window.__METHODS=" + methodsToJson() + ";")
            .replace("/*__FIELDS__*/", "window.__FIELDS=" + fieldsToJson() + ";")
            .replace("/*__PACKAGES__*/", "window.__PACKAGES=" + packagesToJson() + ";")
            .replace("/*__FILES__*/", "window.__FILES=" + filesToJson() + ";")
            .replace("/*__ROOT__*/", "window.__ROOT=" + jstr(rootAbsPath.replace("\\", "/")) + ";");
        FileOutputStream fos = new FileOutputStream(output);
        try { fos.write(html.getBytes("UTF-8")); } finally { fos.close(); }
    }

    // Note: The HTML/CSS/JS below is intentionally inline in this file.
    static String buildHtml(String projectName) {
        StringBuilder h = new StringBuilder(1 << 17);
        appendHead(h, projectName);
        appendBody(h);
        appendScript(h);
        h.append("</body>\n</html>\n");
        return h.toString();
    }

    static void appendDarkVars(StringBuilder h) {
        h.append("--bg:#13161f;--bg-p:#1a1e2a;--bg-i:#232836;");
        h.append("--tx:#e2e4ea;--ts:#9ba0b4;--tm:#636880;--ti:#0d1017;");
        h.append("--ac:#4d8af7;--ad:rgba(77,138,247,.15);");
        h.append("--oc:#3cc47f;--ic:#f06a4f;");
        h.append("--rc:#6fcf97;--wc:#f2994a;--pc:#b45ce6;");
        h.append("--eg:rgba(77,138,247,.2);--eh:rgba(77,138,247,.65);");
        h.append("--bd:rgba(255,255,255,.08);--bs:rgba(255,255,255,.14);");
        h.append("--sh:rgba(0,0,0,.3);--gr:rgba(255,255,255,.03);");
        h.append("--cb:#0f1219;--bb:rgba(77,138,247,.15);--bt:#6fa0ff;");
        h.append("--st:rgba(255,255,255,.12);--warn:#e0b32b;\n");
    }

    static void appendHead(StringBuilder h, String projectName) {
        h.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
        h.append("<meta charset=\"UTF-8\">\n<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n");
        h.append("<title>CallMapper &mdash; ").append(hesc(projectName)).append("</title>\n");
        h.append("<style>\n");
        h.append(":root{");
        h.append("--bg:#f0ede8;--bg-p:#e8e4de;--bg-i:#fff;");
        h.append("--tx:#1a1f2e;--ts:#5a5e6e;--tm:#8b8fa3;--ti:#fff;");
        h.append("--ac:#3d7cf5;--ad:rgba(61,124,245,.12);");
        h.append("--oc:#2ba86f;--ic:#e8573a;");
        h.append("--rc:#27ae60;--wc:#e67e22;--pc:#9b59b6;");
        h.append("--eg:rgba(61,124,245,.25);--eh:rgba(61,124,245,.7);");
        h.append("--bd:rgba(26,31,46,.1);--bs:rgba(26,31,46,.2);");
        h.append("--sh:rgba(26,31,46,.08);--gr:rgba(26,31,46,.04);");
        h.append("--cb:#f5f3ef;--bb:rgba(61,124,245,.1);--bt:#3d7cf5;");
        h.append("--st:rgba(26,31,46,.15);--warn:#c48619;");
        h.append("--mo:'Cascadia Code','JetBrains Mono','Fira Code','SF Mono',Consolas,monospace;");
        h.append("--sa:-apple-system,BlinkMacSystemFont,'Segoe UI',system-ui,sans-serif;");
        h.append("}\n");
        h.append("@media(prefers-color-scheme:dark){:root:not([data-theme=light]){");
        appendDarkVars(h);
        h.append("}}\n");
        h.append(":root[data-theme=dark]{");
        appendDarkVars(h);
        h.append("}\n");
        h.append("*,*::before,*::after{box-sizing:border-box;margin:0;padding:0}\n");
        h.append("html,body{height:100%;overflow:hidden}\n");
        h.append("body{font-family:var(--sa);background:var(--bg);color:var(--tx);font-size:13px;line-height:1.5}\n");
        h.append("::-webkit-scrollbar{width:6px;height:6px}\n");
        h.append("::-webkit-scrollbar-thumb{background:var(--st);border-radius:3px}\n");
        h.append(":root{--lw:260px;--rw:320px}\n");
        h.append("#a{display:grid;grid-template-columns:var(--lw) 1fr var(--rw);grid-template-rows:44px 1fr 28px;height:100vh;position:relative}\n");
        h.append("#a.dc{grid-template-columns:var(--lw) 1fr 0}\n");
        h.append(".rz{position:absolute;top:44px;bottom:28px;width:6px;cursor:col-resize;z-index:20;background:transparent}\n");
        h.append(".rz:hover,.rz.dr{background:var(--ac);opacity:.6}\n");
        h.append("#rzl{left:calc(var(--lw) - 3px)}\n");
        h.append("#rzr{left:calc(100% - var(--rw) - 3px)}\n");
        h.append("#a.dc #rzr{display:none}\n");
        h.append("#a.dc #dp{display:none}\n");
        h.append("#tb{grid-column:1/-1;display:flex;align-items:center;gap:6px;padding:0 10px;background:var(--bg-p);border-bottom:1px solid var(--bd);flex-wrap:wrap}\n");
        h.append(".lo{font-family:var(--mo);font-size:14px;font-weight:700;color:var(--ac);letter-spacing:-.5px;margin-right:6px;user-select:none}\n");
        h.append(".lo span{color:var(--tm);font-weight:400}\n");
        h.append(".tg{display:flex;align-items:center;gap:3px}\n");
        h.append(".tp{width:1px;height:22px;background:var(--bs);margin:0 5px}\n");
        h.append(".sp{flex:1}\n");
        h.append(".b{display:inline-flex;align-items:center;justify-content:center;gap:4px;height:30px;padding:0 9px;border:1px solid var(--bd);border-radius:5px;background:var(--bg-i);color:var(--tx);font-family:var(--sa);font-size:11px;cursor:pointer;white-space:nowrap}\n");
        h.append(".b:hover{border-color:var(--ac);background:var(--ad)}\n");
        h.append(".b:focus-visible{outline:2px solid var(--ac);outline-offset:1px}\n");
        h.append(".b.on{background:var(--ad);border-color:var(--ac);color:var(--ac);font-weight:600}\n");
        h.append(".b svg{width:14px;height:14px;stroke:currentColor;fill:none;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}\n");
        h.append("#st{font-size:10px;color:var(--tm);font-family:var(--mo);font-variant-numeric:tabular-nums}\n");
        h.append("#sb{grid-column:1;grid-row:2;display:flex;flex-direction:column;background:var(--bg-p);border-right:1px solid var(--bd);overflow:hidden}\n");
        h.append(".ss{display:flex;flex-direction:column;overflow:hidden}\n");
        h.append(".sf{flex:0 0 var(--fh,32%);min-height:80px;display:flex;flex-direction:column;overflow:hidden}\n");
        h.append(".sm{flex:1 1 auto;min-height:80px;display:flex;flex-direction:column;overflow:hidden}\n");
        h.append(".vrz{flex:0 0 5px;cursor:row-resize;background:var(--bd)}\n");
        h.append(".vrz:hover,.vrz.dr{background:var(--ac);opacity:.7}\n");
        h.append(".sh{display:flex;align-items:center;justify-content:space-between;padding:7px 10px;font-size:9px;font-weight:600;text-transform:uppercase;letter-spacing:.7px;color:var(--tm);border-bottom:1px solid var(--bd);user-select:none}\n");
        h.append(".sh .c{font-family:var(--mo);font-size:9px;background:var(--bb);color:var(--bt);padding:1px 5px;border-radius:7px;font-weight:500}\n");
        h.append("#sx,#fx{padding:6px 10px;border-bottom:1px solid var(--bd);flex:0 0 auto}\n");
        h.append("#si,#fi{width:100%;height:26px;padding:0 7px 0 24px;border:1px solid var(--bd);border-radius:5px;background:var(--bg-i);color:var(--tx);font-family:var(--mo);font-size:11px;outline:none}\n");
        h.append("#si:focus,#fi:focus{border-color:var(--ac)}\n");
        h.append("#si::placeholder,#fi::placeholder{color:var(--tm)}\n");
        h.append(".sw{position:relative}\n");
        h.append(".sw svg{position:absolute;left:7px;top:50%;transform:translateY(-50%);width:12px;height:12px;stroke:var(--tm);fill:none;stroke-width:2;pointer-events:none}\n");
        h.append(".fl{overflow-y:auto;flex:1;padding:3px 0}\n");
        h.append(".fi{display:flex;align-items:flex-start;gap:6px;padding:4px 10px;font-family:var(--mo);font-size:10px;color:var(--ts);overflow-wrap:break-word;line-height:1.4;cursor:pointer;border-left:2px solid transparent}\n");
        h.append(".fi::before{content:'';flex:0 0 6px;width:6px;height:6px;border-radius:50%;background:var(--tm);margin-top:5px}\n");
        h.append(".fi:hover::before{background:var(--ac)}\n");
        h.append(".fi.actv::before{background:var(--ac)}\n");
        h.append(".fi .ftx{flex:1;min-width:0;overflow-wrap:break-word}\n");
        h.append(".fi:hover{background:var(--ad);color:var(--tx)}\n");
        h.append(".fi.actv{background:var(--ad);border-left-color:var(--ac);color:var(--tx);font-weight:600}\n");
        h.append(".ml{overflow-y:auto;flex:1;padding:3px 0}\n");
        h.append(".mi{display:flex;align-items:flex-start;gap:5px;padding:4px 10px;font-family:var(--mo);font-size:10px;color:var(--ts);cursor:pointer;border-left:2px solid transparent}\n");
        h.append(".mi .cd{margin-top:3px}\n");
        h.append(".mi:hover{background:var(--ad)}\n");
        h.append(".mi.sel{background:var(--ad);border-left-color:var(--ac);color:var(--tx)}\n");
        h.append(".mi.dead{color:var(--ic);opacity:.85}\n");
        h.append(".mi.cx-hi{font-weight:600}\n");
        h.append(".mi .cx{margin-left:auto;font-size:9px;color:var(--tm);padding:0 4px}\n");
        h.append(".mi.dead .cx{color:var(--ic)}\n");
        h.append(".cd{width:7px;height:7px;border-radius:50%;flex-shrink:0}\n");
        h.append(".mn{flex:1;overflow-wrap:break-word;line-height:1.4;min-width:0}\n");
        h.append("#cw{grid-column:2;grid-row:2;position:relative;overflow:hidden;background:var(--cb)}\n");
        h.append("#gc{position:absolute;inset:0;width:100%;height:100%}\n");
        h.append("#mm{position:absolute;bottom:10px;right:10px;width:150px;height:100px;background:var(--bg-p);border:1px solid var(--bd);border-radius:5px;box-shadow:0 2px 6px var(--sh)}\n");
        h.append("#cc{position:absolute;bottom:10px;left:10px;display:flex;flex-direction:column;gap:2px}\n");
        h.append("#cc button{width:30px;height:30px;display:flex;align-items:center;justify-content:center;border:1px solid var(--bd);border-radius:5px;background:var(--bg-p);color:var(--tx);cursor:pointer;box-shadow:0 1px 3px var(--sh)}\n");
        h.append("#cc button:hover{background:var(--ad)}\n");
        h.append("#cc button svg{width:14px;height:14px;stroke:currentColor;fill:none;stroke-width:2}\n");
        h.append("#lg{position:absolute;top:10px;right:10px;background:var(--bg-p);border:1px solid var(--bd);border-radius:5px;padding:8px 12px;font-size:10px;box-shadow:0 2px 6px var(--sh);display:none}\n");
        h.append("#lg.v{display:block}\n");
        h.append("#lg h4{font-size:9px;text-transform:uppercase;letter-spacing:.5px;color:var(--tm);margin-bottom:5px}\n");
        h.append(".lr{display:flex;align-items:center;gap:6px;margin-bottom:3px;color:var(--ts)}\n");
        h.append(".lr .lw{width:10px;height:3px;border-radius:2px}\n");
        h.append("#pf{position:absolute;top:10px;left:10px;background:var(--bg-p);border:1px solid var(--bd);border-radius:5px;padding:6px 10px;font-size:10px;box-shadow:0 2px 6px var(--sh);color:var(--ts);max-width:340px;display:none}\n");
        h.append("#pf.v{display:block}\n");
        h.append("#pf .pfr{margin:2px 0;font-family:var(--mo);font-size:10px}\n");
        h.append("#pf .pfx{cursor:pointer;color:var(--tm);float:right;margin-left:8px}\n");
        h.append("#pf .pfa{color:var(--ac);cursor:pointer;text-decoration:underline}\n");
        h.append("#dp{grid-column:3;grid-row:2;display:flex;flex-direction:column;background:var(--bg-p);border-left:1px solid var(--bd);overflow:hidden}\n");
        h.append(".ph{padding:8px 10px;border-bottom:1px solid var(--bd);display:flex;align-items:flex-start;justify-content:space-between;gap:4px}\n");
        h.append(".ph h3{font-family:var(--mo);font-size:12px;font-weight:600;line-height:1.4;word-break:break-word;flex:1}\n");
        h.append(".ph .cite{font-family:var(--mo);font-size:10px;color:var(--ac);margin-top:3px;cursor:pointer}\n");
        h.append(".ph .cite:hover{text-decoration:underline}\n");
        h.append(".xb{width:22px;height:22px;display:flex;align-items:center;justify-content:center;border:none;background:none;color:var(--tm);cursor:pointer;border-radius:3px;flex-shrink:0}\n");
        h.append(".xb:hover{background:var(--ad);color:var(--tx)}\n");
        h.append(".pmeta{padding:6px 10px;background:var(--bg-i);border-bottom:1px solid var(--bd);display:flex;flex-wrap:wrap;gap:8px;font-size:10px;color:var(--tm);font-family:var(--mo)}\n");
        h.append(".pmeta span b{color:var(--tx);font-weight:600}\n");
        h.append(".pact{padding:6px 10px;display:flex;gap:4px;border-bottom:1px solid var(--bd);flex-wrap:wrap}\n");
        h.append(".pact .b{font-size:10px;height:24px;padding:0 7px}\n");
        h.append("#dc{flex:1;overflow-y:auto;padding:10px}\n");
        h.append(".dg{margin-bottom:14px}\n");
        h.append(".dl{display:flex;align-items:center;gap:5px;font-size:9px;font-weight:600;text-transform:uppercase;letter-spacing:.5px;color:var(--tm);margin-bottom:5px}\n");
        h.append(".dt{width:7px;height:7px;border-radius:50%}\n");
        h.append(".dt.o{background:var(--oc)}\n");
        h.append(".dt.i{background:var(--ic)}\n");
        h.append(".dt.r{background:var(--rc)}\n");
        h.append(".dt.w{background:var(--wc)}\n");
        h.append(".di{padding:5px 7px;font-family:var(--mo);font-size:10px;color:var(--ts);border-radius:3px;line-height:1.5;overflow-wrap:break-word}\n");
        h.append(".ph h3{overflow-wrap:break-word;word-break:normal}\n");
        h.append(".ph .cite{overflow-wrap:break-word;word-break:normal}\n");
        h.append(".rcv{padding:5px 7px 2px 4px;font-family:var(--mo);font-size:10px;color:var(--tx);margin-top:4px;border-top:1px dashed var(--bd)}\n");
        h.append(".rcv:first-child{border-top:none;margin-top:0}\n");
        h.append(".rcv .rn{color:var(--ac);font-weight:600}\n");
        h.append(".rcv .rtyp{color:var(--oc);font-weight:normal;margin-left:5px}\n");
        h.append(".rcv .rsrc{font-size:8px;color:var(--tm);text-transform:uppercase;letter-spacing:.5px;margin-left:5px;padding:0 4px;border:1px solid var(--bd);border-radius:3px}\n");
        h.append(".rcv .rct{margin-left:auto;color:var(--tm);font-size:9px}\n");
        h.append(".rcv{display:flex;align-items:center;gap:4px}\n");
        h.append(".di .dn{cursor:pointer}\n");
        h.append(".di .dn:hover{background:var(--ad);color:var(--tx);border-radius:3px;padding:1px 3px;margin:-1px -3px}\n");
        h.append(".di .cite{display:inline-block;color:var(--ac);font-size:9px;cursor:pointer;margin-left:8px;max-width:100%;overflow-wrap:break-word;vertical-align:baseline}\n");
        h.append(".di .cite:hover{text-decoration:underline}\n");
        h.append(".de{padding:3px 7px;font-size:10px;color:var(--tm);font-style:italic}\n");
        h.append("#br{grid-column:1/-1;grid-row:3;display:flex;align-items:center;gap:10px;padding:0 10px;background:var(--bg-p);border-top:1px solid var(--bd);font-size:10px;color:var(--tm);font-family:var(--mo);font-variant-numeric:tabular-nums}\n");
        h.append(".sd{width:5px;height:5px;border-radius:50%;background:var(--oc)}\n");
        h.append("#tt{position:fixed;padding:5px 8px;background:var(--tx);color:var(--bg);font-family:var(--mo);font-size:10px;border-radius:3px;pointer-events:none;z-index:40;display:none;box-shadow:0 2px 6px var(--sh);max-width:280px;word-break:break-all}\n");
        h.append(".toast{position:fixed;bottom:40px;left:50%;transform:translateX(-50%) translateY(16px);padding:6px 14px;background:var(--tx);color:var(--bg);font-size:11px;border-radius:5px;box-shadow:0 3px 10px var(--sh);opacity:0;transition:opacity .3s,transform .3s;z-index:100;pointer-events:none}\n");
        h.append(".toast.v{opacity:1;transform:translateX(-50%) translateY(0)}\n");
        h.append(".mo{position:fixed;inset:0;background:rgba(0,0,0,.4);display:flex;align-items:center;justify-content:center;z-index:50}\n");
        h.append(".md{background:var(--bg-p);border:1px solid var(--bd);border-radius:8px;box-shadow:0 6px 24px var(--sh);width:460px;max-height:70vh;overflow-y:auto;padding:16px}\n");
        h.append(".md h2{font-size:14px;margin-bottom:8px}\n");
        h.append(".md p,.md li{font-size:12px;color:var(--ts);line-height:1.7}\n");
        h.append(".md ul{padding-left:18px;margin:6px 0}\n");
        h.append(".md .cl{float:right;cursor:pointer;color:var(--tm);font-size:18px;line-height:1;border:none;background:none}\n");
        h.append(".md .cl:hover{color:var(--tx)}\n");
        h.append("@media(prefers-reduced-motion:reduce){*{transition-duration:0s!important}}\n");
        h.append("</style>\n</head>\n");
    }

    static void appendBody(StringBuilder h) {
        h.append("<body>\n<div id=\"a\" class=\"dc\">\n");
        h.append("<div id=\"tb\">\n");
        h.append("  <div class=\"lo\">CallMapper</div><div class=\"tp\"></div>\n");
        h.append("  <div class=\"tg\">\n");
        h.append("    <button class=\"b\" id=\"bla\" title=\"Re-layout\"><svg viewBox=\"0 0 24 24\"><polyline points=\"23 4 23 10 17 10\"/><path d=\"M20.49 15a9 9 0 11-2.12-9.36L23 10\"/></svg>Layout</button>\n");
        h.append("    <button class=\"b\" id=\"bfi\" title=\"Fit\"><svg viewBox=\"0 0 24 24\"><path d=\"M8 3H5a2 2 0 00-2 2v3m18 0V5a2 2 0 00-2-2h-3m0 18h3a2 2 0 002-2v-3M3 16v3a2 2 0 002 2h3\"/></svg>Fit</button>\n");
        h.append("    <button class=\"b\" id=\"bsf\" title=\"Toggle fields\"><svg viewBox=\"0 0 24 24\"><rect x=\"3\" y=\"3\" width=\"7\" height=\"7\"/><rect x=\"14\" y=\"3\" width=\"7\" height=\"7\"/><rect x=\"3\" y=\"14\" width=\"7\" height=\"7\"/><rect x=\"14\" y=\"14\" width=\"7\" height=\"7\"/></svg>Fields</button>\n");
        h.append("    <button class=\"b on\" id=\"bgr\" title=\"Toggle class grouping vs free spread\"><svg viewBox=\"0 0 24 24\"><circle cx=\"7\" cy=\"7\" r=\"3\"/><circle cx=\"17\" cy=\"7\" r=\"3\"/><circle cx=\"7\" cy=\"17\" r=\"3\"/><circle cx=\"17\" cy=\"17\" r=\"3\"/></svg>Cluster</button>\n");
        h.append("    <button class=\"b\" id=\"bpk\" title=\"Group by package\"><svg viewBox=\"0 0 24 24\"><path d=\"M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z\"/></svg>Packages</button>\n");
        h.append("    <button class=\"b\" id=\"bdc\" title=\"Highlight dead code\"><svg viewBox=\"0 0 24 24\"><path d=\"M12 22s-8-4.5-8-11.8A5.2 5.2 0 0112 5a5.2 5.2 0 018 5.2C20 17.5 12 22 12 22z\"/><line x1=\"6\" y1=\"6\" x2=\"18\" y2=\"18\"/></svg>Dead</button>\n");
        h.append("    <button class=\"b\" id=\"bcx\" title=\"Highlight complexity\"><svg viewBox=\"0 0 24 24\"><path d=\"M3 12h4l3-9 4 18 3-9h4\"/></svg>Complexity</button>\n");
        h.append("    <button class=\"b\" id=\"blg\" title=\"Legend\"><svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"10\"/><line x1=\"12\" y1=\"16\" x2=\"12\" y2=\"12\"/><line x1=\"12\" y1=\"8\" x2=\"12.01\" y2=\"8\"/></svg></button>\n");
        h.append("  </div>\n");
        h.append("  <div class=\"sp\"></div><div id=\"st\"></div><div class=\"tp\"></div>\n");
        h.append("  <div class=\"tg\">\n");
        h.append("    <button class=\"b\" id=\"bed\" title=\"Change editor for citation clicks (VS Code / Cursor / IntelliJ)\">Editor: VS Code</button>\n");
        h.append("    <button class=\"b\" id=\"bcs\" title=\"Export CSV\"><svg viewBox=\"0 0 24 24\"><path d=\"M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4\"/><polyline points=\"7 10 12 15 17 10\"/><line x1=\"12\" y1=\"15\" x2=\"12\" y2=\"3\"/></svg>CSV</button>\n");
        h.append("    <button class=\"b\" id=\"bin\" title=\"About\"><svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"10\"/><path d=\"M9.09 9a3 3 0 015.83 1c0 2-3 3-3 3\"/><line x1=\"12\" y1=\"17\" x2=\"12.01\" y2=\"17\"/></svg></button>\n");
        h.append("    <button class=\"b\" id=\"bth\" title=\"Theme\"><svg viewBox=\"0 0 24 24\"><path d=\"M21 12.79A9 9 0 1111.21 3 7 7 0 0021 12.79z\"/></svg></button>\n");
        h.append("  </div>\n");
        h.append("</div>\n");
        h.append("<div id=\"sb\">\n");
        h.append("  <div class=\"ss sf\">\n");
        h.append("    <div class=\"sh\">Files <span class=\"c\" id=\"fc\">0</span></div>\n");
        h.append("    <div id=\"fx\"><div class=\"sw\"><svg viewBox=\"0 0 24 24\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><circle cx=\"11\" cy=\"11\" r=\"8\"/><line x1=\"21\" y1=\"21\" x2=\"16.65\" y2=\"16.65\"/></svg><input type=\"text\" id=\"fi\" placeholder=\"Search files...\" autocomplete=\"off\" spellcheck=\"false\"></div></div>\n");
        h.append("    <div class=\"fl\" id=\"fls\"></div>\n");
        h.append("  </div>\n");
        h.append("  <div class=\"vrz\" id=\"vrz\" title=\"Drag to resize\"></div>\n");
        h.append("  <div class=\"ss sm\">\n");
        h.append("    <div class=\"sh\">Methods <span class=\"c\" id=\"mc\">0</span></div>\n");
        h.append("    <div id=\"sx\"><div class=\"sw\"><svg viewBox=\"0 0 24 24\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><circle cx=\"11\" cy=\"11\" r=\"8\"/><line x1=\"21\" y1=\"21\" x2=\"16.65\" y2=\"16.65\"/></svg><input type=\"text\" id=\"si\" placeholder=\"Search methods... (/ to focus)\" autocomplete=\"off\" spellcheck=\"false\"></div></div>\n");
        h.append("    <div class=\"ml\" id=\"mls\"></div>\n");
        h.append("  </div>\n");
        h.append("</div>\n");
        h.append("<div id=\"cw\">\n");
        h.append("  <canvas id=\"gc\"></canvas>\n");
        h.append("  <div id=\"pf\"></div>\n");
        h.append("  <div id=\"lg\"><h4>Legend</h4>");
        h.append("<div class=\"lr\"><span class=\"lw\" style=\"background:var(--oc)\"></span>Calls (outbound)</div>");
        h.append("<div class=\"lr\"><span class=\"lw\" style=\"background:var(--ic)\"></span>Called by (inbound)</div>");
        h.append("<div class=\"lr\"><span class=\"lw\" style=\"background:var(--rc)\"></span>Reads field</div>");
        h.append("<div class=\"lr\"><span class=\"lw\" style=\"background:var(--wc)\"></span>Writes field</div>");
        h.append("<div class=\"lr\"><span class=\"lw\" style=\"background:var(--pc)\"></span>Path found</div>");
        h.append("<h4 style=\"margin-top:8px\">Node shape</h4>");
        h.append("<div class=\"lr\">&#9679; method &nbsp; &#9632; field</div>");
        h.append("<div class=\"lr\" style=\"color:var(--ic)\">&#9679; dead code (no callers)</div>");
        h.append("</div>\n");
        h.append("  <canvas id=\"mm\" width=\"150\" height=\"100\"></canvas>\n");
        h.append("  <div id=\"cc\">\n");
        h.append("    <button id=\"bzi\" title=\"Zoom in\"><svg viewBox=\"0 0 24 24\"><line x1=\"12\" y1=\"5\" x2=\"12\" y2=\"19\"/><line x1=\"5\" y1=\"12\" x2=\"19\" y2=\"12\"/></svg></button>\n");
        h.append("    <button id=\"bzo\" title=\"Zoom out\"><svg viewBox=\"0 0 24 24\"><line x1=\"5\" y1=\"12\" x2=\"19\" y2=\"12\"/></svg></button>\n");
        h.append("  </div>\n");
        h.append("</div>\n");
        h.append("<div id=\"dp\">\n");
        h.append("  <div class=\"ph\"><div style=\"flex:1;min-width:0\"><h3 id=\"dn\">Method</h3><div class=\"cite\" id=\"dcite\" title=\"Click to copy\"></div></div><button class=\"xb\" id=\"dcl\" title=\"Close\"><svg width=\"12\" height=\"12\" viewBox=\"0 0 24 24\" stroke=\"currentColor\" fill=\"none\" stroke-width=\"2\"><line x1=\"18\" y1=\"6\" x2=\"6\" y2=\"18\"/><line x1=\"6\" y1=\"6\" x2=\"18\" y2=\"18\"/></svg></button></div>\n");
        h.append("  <div class=\"pmeta\" id=\"pmeta\"></div>\n");
        h.append("  <div class=\"pact\">");
        h.append("<button class=\"b\" id=\"broot\" title=\"Set as root -- show tree of what this method calls\">Root (calls)</button>");
        h.append("<button class=\"b\" id=\"brootin\" title=\"Set as root -- show tree of what calls this method\">Root (callers)</button>");
        h.append("<button class=\"b\" id=\"bpath\" title=\"Find path to another method\">Find path</button>");
        h.append("<button class=\"b\" id=\"bimp\" title=\"Show all transitive callers\">Impact</button>");
        h.append("<button class=\"b\" id=\"bclr\" title=\"Clear overlay/root\">Clear</button></div>\n");
        h.append("  <div id=\"dc\"></div>\n");
        h.append("</div>\n");
        h.append("<div id=\"br\"><span class=\"sd\"></span><span id=\"sx2\">Ready</span><div class=\"sp\"></div><span id=\"zl\">100%</span></div>\n");
        h.append("<div class=\"rz\" id=\"rzl\" title=\"Drag to resize left sidebar\"></div>\n");
        h.append("<div class=\"rz\" id=\"rzr\" title=\"Drag to resize right sidebar\"></div>\n");
        h.append("</div>\n<div id=\"tt\"></div>\n");
    }

    static void appendScript(StringBuilder h) {
        h.append("<script>\n");
        h.append("/*__METHODS__*/\n/*__FIELDS__*/\n/*__PACKAGES__*/\n/*__FILES__*/\n/*__ROOT__*/\n");
        h.append("(function(){\n'use strict';\n");
        h.append("var $=function(s){return document.querySelector(s)};\n");
        h.append("var cv=$('#gc'),cx=cv.getContext('2d'),mc=$('#mm'),mx=mc.getContext('2d');\n");
        h.append("var P=['#3d7cf5','#e8573a','#2ba86f','#b45ce6','#e6a520','#20b2c4','#e0598b','#7c8f45','#c75a3a','#5a7ce6','#45a394','#c44dbb','#8b7535','#3aafcf','#d44d6e'];\n");
        h.append("var CM={},CI=0;\n");
        h.append("function cc(c){if(!CM[c]){CM[c]=P[CI%P.length];CI++}return CM[c]}\n");
        // Build lookup maps
        h.append("var M=window.__METHODS,F=window.__FIELDS,PKG=window.__PACKAGES,FILES=window.__FILES;\n");
        h.append("var cM={},bM={},rM={},wM={},k,k2,i,j;\n");
        h.append("for(k in M){cM[k]={};var m=M[k];for(i=0;i<m.c.length;i++)cM[k][m.c[i][0]]=m.c[i][1];");
        h.append("rM[k]={};for(i=0;i<m.r.length;i++)rM[k][m.r[i][0]]=m.r[i][1];");
        h.append("wM[k]={};for(i=0;i<m.w.length;i++)wM[k][m.w[i][0]]=m.w[i][1]}\n");
        h.append("for(k in cM)for(k2 in cM[k]){if(!bM[k2])bM[k2]={};bM[k2][k]=cM[k][k2]}\n");
        h.append("function ks(o){var r=[];if(!o)return r;for(var x in o)if(o.hasOwnProperty(x))r.push(x);return r.sort()}\n");
        h.append("function has(o,k){return o&&o.hasOwnProperty&&o.hasOwnProperty(k)}\n");
        h.append("function sz(o){var n=0;for(var x in o)if(o.hasOwnProperty(x))n++;return n}\n");
        h.append("function ncl(id){var d=id.indexOf('.');return d>0?id.substring(0,d):'?'}\n");
        h.append("function pkgOf(id){var c=ncl(id);return PKG[c]||''}\n");
        h.append("function isField(id){return has(F,id)}\n");
        h.append("function isMethod(id){return has(M,id)}\n");
        // State
        h.append("var S={n:[],e:[],sel:null,hov:null,px:0,py:0,zm:1,dr:null,pn:false,tx:0,ty:0,sf:false,dead:false,pk:false,cx:false,pathA:null,pathNodes:{},impactNodes:{},pickPath:false,fileFocus:null,root:null,rootLevels:{},rootDepth:0,rootDir:'out',grouped:true};\n");
        h.append("var dp={x:0,y:0},lm={x:0,y:0};\n");
        // Graph build
        h.append("function build(){\n");
        h.append("  var ns={};for(k in cM){ns[k]=1;for(k2 in cM[k])ns[k2]=1}\n");
        h.append("  if(S.sf){for(k in rM)for(k2 in rM[k])ns[k2]=1;for(k in wM)for(k2 in wM[k])ns[k2]=1}\n");
        // File focus filter: only keep methods/fields in target file OR connected to it
        h.append("  if(S.fileFocus){\n");
        h.append("    var inF={},conn={};\n");
        h.append("    for(k in M)if(M[k].f===S.fileFocus)inF[k]=1;\n");
        h.append("    for(k in F)if(F[k].f===S.fileFocus)inF[k]=1;\n");
        h.append("    for(k in inF)conn[k]=1;\n");
        h.append("    for(k in cM)for(k2 in cM[k]){if(inF[k]&&!inF[k2])conn[k2]=1;if(inF[k2]&&!inF[k])conn[k]=1}\n");
        h.append("    for(k in rM)for(k2 in rM[k]){if(inF[k]&&!inF[k2])conn[k2]=1;if(inF[k2]&&!inF[k])conn[k]=1}\n");
        h.append("    for(k in wM)for(k2 in wM[k]){if(inF[k]&&!inF[k2])conn[k2]=1;if(inF[k2]&&!inF[k])conn[k]=1}\n");
        h.append("    var ns2={};for(k in ns)if(conn[k])ns2[k]=1;ns=ns2;\n");
        h.append("  }\n");
        // Root mode: BFS from root, keep only reachable nodes up to rootDepth
        h.append("  if(S.root){\n");
        h.append("    S.rootLevels={};S.rootLevels[S.root]=0;\n");
        h.append("    var q=[S.root],maxD=S.rootDepth>0?S.rootDepth:99;\n");
        h.append("    while(q.length){var nd=q.shift(),d=S.rootLevels[nd];if(d>=maxD)continue;\n");
        h.append("      var neigh=S.rootDir==='out'?cM[nd]:bM[nd];\n");
        h.append("      if(neigh)for(var nx in neigh){if(S.rootLevels[nx]===undefined){S.rootLevels[nx]=d+1;q.push(nx)}}\n");
        // Also include field reads/writes at same level for outbound direction
        h.append("      if(S.sf&&S.rootDir==='out'){var rn=rM[nd];if(rn)for(var nx in rn)if(S.rootLevels[nx]===undefined)S.rootLevels[nx]=d+1;\n");
        h.append("        var wn=wM[nd];if(wn)for(var nx in wn)if(S.rootLevels[nx]===undefined)S.rootLevels[nx]=d+1}\n");
        h.append("    }\n");
        h.append("    var ns3={};for(k in ns)if(S.rootLevels[k]!==undefined)ns3[k]=1;ns=ns3;\n");
        h.append("  }\n");
        h.append("  var ar=ks(ns),dpr=devicePixelRatio||1,cxx=cv.width/2/dpr,cyy=cv.height/2/dpr,nm={};\n");
        h.append("  S.n=[];var spread=Math.max(Math.min(cxx,cyy)*0.7,Math.sqrt(ar.length)*35);\n");
        // Group nodes by level when in root mode for hierarchical initial layout
        h.append("  var byLevel={};if(S.root){for(i=0;i<ar.length;i++){var lv=S.rootLevels[ar[i]]||0;if(!byLevel[lv])byLevel[lv]=[];byLevel[lv].push(ar[i])}}\n");
        h.append("  for(i=0;i<ar.length;i++){\n");
        h.append("    var nx,ny;\n");
        h.append("    if(S.root){var lv=S.rootLevels[ar[i]]||0,peers=byLevel[lv]||[],idx=peers.indexOf(ar[i]);\n");
        h.append("      var lvGap=Math.max(180,Math.min(280,cxx*0.4));var rowGap=Math.max(40,Math.min(70,500/Math.max(1,peers.length)));\n");
        h.append("      nx=100+lv*lvGap;ny=cyy+(idx-(peers.length-1)/2)*rowGap;\n");
        h.append("    }else{var a=2*Math.PI*i/ar.length;nx=cxx+spread*Math.cos(a)+(Math.random()-.5)*80;ny=cyy+spread*Math.sin(a)+(Math.random()-.5)*80}\n");
        h.append("    S.n.push({id:ar[i],cl:ncl(ar[i]),pk:pkgOf(ar[i]),f:isField(ar[i]),lv:S.root?(S.rootLevels[ar[i]]||0):-1,x:nx,y:ny,vx:0,vy:0,r:6});\n");
        h.append("    nm[ar[i]]=i;\n");
        h.append("  }\n");
        h.append("  S.e=[];for(k in cM)for(k2 in cM[k]){var si=nm[k],ti=nm[k2];if(si!==undefined&&ti!==undefined&&si!==ti)S.e.push({s:si,t:ti,tp:'c'})}\n");
        h.append("  if(S.sf){\n");
        h.append("    for(k in rM)for(k2 in rM[k]){var si=nm[k],ti=nm[k2];if(si!==undefined&&ti!==undefined&&si!==ti)S.e.push({s:si,t:ti,tp:'r'})}\n");
        h.append("    for(k in wM)for(k2 in wM[k]){var si=nm[k],ti=nm[k2];if(si!==undefined&&ti!==undefined&&si!==ti)S.e.push({s:si,t:ti,tp:'w'})}\n");
        h.append("  }\n");
        // Compute connected components (undirected) so disconnected islands can be laid out separately
        h.append("  var adj={};for(var ei=0;ei<S.e.length;ei++){var eS=S.n[S.e[ei].s].id,eT=S.n[S.e[ei].t].id;if(!adj[eS])adj[eS]=[];if(!adj[eT])adj[eT]=[];adj[eS].push(eT);adj[eT].push(eS)}\n");
        h.append("  var cmap={},cid=0;\n");
        h.append("  for(var ci=0;ci<S.n.length;ci++){var idI=S.n[ci].id;if(cmap[idI]!==undefined)continue;var q=[idI];cmap[idI]=cid;while(q.length){var cu=q.shift();if(adj[cu])for(var ki=0;ki<adj[cu].length;ki++){var nb=adj[cu][ki];if(cmap[nb]===undefined){cmap[nb]=cid;q.push(nb)}}}cid++}\n");
        h.append("  for(var ci=0;ci<S.n.length;ci++)S.n[ci].comp=cmap[S.n[ci].id];S.nComp=cid;\n");
        // Group nodes by CLASS (primary) when grouped mode; otherwise single circular spread
        h.append("  if(S.grouped){\n");
        h.append("    var clsGroups={};for(var ci=0;ci<S.n.length;ci++){var cl=S.n[ci].cl||'?';if(!clsGroups[cl])clsGroups[cl]=[];clsGroups[cl].push(S.n[ci])}\n");
        h.append("    var clsArr=[];for(var cl in clsGroups)clsArr.push({id:cl,nodes:clsGroups[cl],size:clsGroups[cl].length});\n");
        h.append("    clsArr.sort(function(a,b){return b.size-a.size});\n");
        h.append("    var gCols=Math.ceil(Math.sqrt(clsArr.length)),gRows=Math.ceil(clsArr.length/gCols);\n");
        h.append("    var regionW=Math.max(900,cxx*4/gCols),regionH=Math.max(700,cyy*4/gRows);\n");
        h.append("    for(var gi=0;gi<clsArr.length;gi++){var col=gi%gCols,row=Math.floor(gi/gCols);var rcx=(col+0.5)*regionW,rcy=(row+0.5)*regionH;var grp=clsArr[gi].nodes;var rSpread=Math.max(90,Math.sqrt(grp.length)*65);\n");
        h.append("      for(var gj=0;gj<grp.length;gj++){var a=2*Math.PI*gj/grp.length;grp[gj].x=rcx+rSpread*Math.cos(a)+(Math.random()-.5)*80;grp[gj].y=rcy+rSpread*Math.sin(a)+(Math.random()-.5)*80;grp[gj].vx=0;grp[gj].vy=0;grp[gj].rcx=rcx;grp[gj].rcy=rcy}}\n");
        h.append("  }else{\n");
        h.append("    var bigR=Math.max(400,Math.sqrt(S.n.length)*80);\n");
        h.append("    for(var gj=0;gj<S.n.length;gj++){var a=2*Math.PI*gj/S.n.length;S.n[gj].x=cxx+bigR*Math.cos(a)+(Math.random()-.5)*100;S.n[gj].y=cyy+bigR*Math.sin(a)+(Math.random()-.5)*100;S.n[gj].vx=0;S.n[gj].vy=0;S.n[gj].rcx=cxx;S.n[gj].rcy=cyy}\n");
        h.append("  }\n");
        h.append("  var hE={};for(var ei=0;ei<S.e.length;ei++){hE[S.n[S.e[ei].s].id]=1;hE[S.n[S.e[ei].t].id]=1}\n");
        h.append("  for(k in rM){hE[k]=1;for(k2 in rM[k])hE[k2]=1}\n");
        h.append("  for(k in wM){hE[k]=1;for(k2 in wM[k])hE[k2]=1}\n");
        h.append("  var kept=[],rmap={};for(i=0;i<S.n.length;i++){if(has(hE,S.n[i].id)){rmap[i]=kept.length;kept.push(S.n[i])}}\n");
        h.append("  var ke=[];for(var ei=0;ei<S.e.length;ei++){var s2=rmap[S.e[ei].s],t2=rmap[S.e[ei].t];if(s2!==undefined&&t2!==undefined)ke.push({s:s2,t:t2,tp:S.e[ei].tp})}\n");
        h.append("  S.n=kept;S.e=ke;\n");
        h.append("  updUI();startPh(1.0);\n");
        h.append("}\n");
        // Physics
        h.append("var PH={run:false,cool:1.0,tid:0};\n");
        h.append("function startPh(c){PH.cool=c||PH.cool;if(!PH.run){PH.run=true;PH.tid=requestAnimationFrame(phTick)}}\n");
        h.append("function phTick(){\n");
        h.append("  var n=S.n,e=S.e,i,j,dx,dy,d2,d,f,mV=0,N=n.length;\n");
        h.append("  var cool=PH.cool;\n");
        h.append("  var rep=Math.max(4000,N*220);\n");
        h.append("  var rest=Math.max(220,Math.sqrt(N)*70);\n");
        h.append("  var spr=0.0022,damp=0.82,grav=0.00015*cool;\n");
        h.append("  var dpr=devicePixelRatio||1,ccx=cv.width/dpr/2,ccy=cv.height/dpr/2;\n");
        h.append("  if(S.dr){S.dr.x+=(S.tx-S.dr.x)*0.4;S.dr.y+=(S.ty-S.dr.y)*0.4;S.dr.vx=0;S.dr.vy=0}\n");
        h.append("  for(i=0;i<N;i++)for(j=i+1;j<N;j++){\n");
        h.append("    dx=n[i].x-n[j].x;dy=n[i].y-n[j].y;d2=dx*dx+dy*dy;if(d2<4)d2=4;d=Math.sqrt(d2);\n");
        h.append("    var rf=rep;if(S.grouped&&n[i].cl!==n[j].cl)rf*=3.5;\n");
        h.append("    if(S.pk&&n[i].pk!==n[j].pk)rf*=2;\n");
        h.append("    f=rf/d2;n[i].vx+=dx/d*f;n[i].vy+=dy/d*f;n[j].vx-=dx/d*f;n[j].vy-=dy/d*f;\n");
        h.append("  }\n");
        h.append("  for(j=0;j<e.length;j++){var s=n[e[j].s],t=n[e[j].t];dx=t.x-s.x;dy=t.y-s.y;d=Math.sqrt(dx*dx+dy*dy)||1;f=(d-rest)*spr;s.vx+=dx/d*f;s.vy+=dy/d*f;t.vx-=dx/d*f;t.vy-=dy/d*f}\n");
        // Class cohesion (only when grouped mode): pull same-class nodes toward class centroid
        h.append("  if(S.grouped){var clC={};for(i=0;i<N;i++){var cl=n[i].cl||'?';if(!clC[cl])clC[cl]={x:0,y:0,n:0};clC[cl].x+=n[i].x;clC[cl].y+=n[i].y;clC[cl].n++}\n");
        h.append("   for(var cl in clC){clC[cl].x/=clC[cl].n;clC[cl].y/=clC[cl].n}\n");
        h.append("   for(i=0;i<N;i++){var cl=n[i].cl||'?',cc0=clC[cl];n[i].vx+=(cc0.x-n[i].x)*0.045;n[i].vy+=(cc0.y-n[i].y)*0.045}}\n");
        // Additional package cohesion when Packages mode
        h.append("  if(S.pk){var pkC={};for(i=0;i<N;i++){var pk=n[i].pk||'?';if(!pkC[pk])pkC[pk]={x:0,y:0,n:0};pkC[pk].x+=n[i].x;pkC[pk].y+=n[i].y;pkC[pk].n++}\n");
        h.append("   for(var pk in pkC){pkC[pk].x/=pkC[pk].n;pkC[pk].y/=pkC[pk].n}\n");
        h.append("   for(i=0;i<N;i++){var pk=n[i].pk||'?',pc=pkC[pk];n[i].vx+=(pc.x-n[i].x)*0.025;n[i].vy+=(pc.y-n[i].y)*0.025}}\n");
        // Root mode: pull each node toward its level's x-column so tree stays horizontal
        h.append("  if(S.root){var lvGap=Math.max(180,Math.min(280,ccx*0.4));\n");
        h.append("   for(i=0;i<N;i++){if(n[i].lv>=0){var tx=100+n[i].lv*lvGap;n[i].vx+=(tx-n[i].x)*0.08}}}\n");
        // Gravity toward each node's own component region (not global center) -- so islands stay separated
        h.append("  for(i=0;i<N;i++){if(S.dr===n[i])continue;var tx=n[i].rcx!==undefined?n[i].rcx:ccx,ty=n[i].rcy!==undefined?n[i].rcy:ccy;n[i].vx+=(tx-n[i].x)*grav;n[i].vy+=(ty-n[i].y)*grav;n[i].vx*=damp;n[i].vy*=damp;n[i].x+=n[i].vx;n[i].y+=n[i].vy;var v=Math.abs(n[i].vx)+Math.abs(n[i].vy);if(v>mV)mV=v}\n");
        h.append("  PH.cool*=0.994;ren();\n");
        h.append("  if(S.dr||mV>0.15||PH.cool>0.005){PH.tid=requestAnimationFrame(phTick)}else{PH.run=false;PH.cool=0}\n");
        h.append("}\n");
        // Render
        h.append("function ren(){\n");
        h.append("  var dpr=devicePixelRatio||1,w=cv.width/dpr,ht=cv.height/dpr;\n");
        h.append("  cx.setTransform(dpr,0,0,dpr,0,0);cx.clearRect(0,0,w,ht);\n");
        h.append("  cx.save();cx.translate(S.px,S.py);cx.scale(S.zm,S.zm);\n");
        h.append("  var cs=getComputedStyle(document.documentElement);\n");
        h.append("  var gs=40;cx.strokeStyle=cs.getPropertyValue('--gr').trim();cx.lineWidth=0.5/S.zm;\n");
        h.append("  var gx=Math.floor(-S.px/S.zm/gs)*gs-gs,gy=Math.floor(-S.py/S.zm/gs)*gs-gs,gxe=gx+w/S.zm+gs*2,gye=gy+ht/S.zm+gs*2;\n");
        h.append("  for(var x=gx;x<=gxe;x+=gs){cx.beginPath();cx.moveTo(x,gy);cx.lineTo(x,gye);cx.stroke()}\n");
        h.append("  for(var y=gy;y<=gye;y+=gs){cx.beginPath();cx.moveTo(gx,y);cx.lineTo(gxe,y);cx.stroke()}\n");
        h.append("  var ec=cs.getPropertyValue('--eg').trim(),ehi=cs.getPropertyValue('--eh').trim();\n");
        h.append("  var occ=cs.getPropertyValue('--oc').trim(),icc=cs.getPropertyValue('--ic').trim();\n");
        h.append("  var rcc=cs.getPropertyValue('--rc').trim(),wcc=cs.getPropertyValue('--wc').trim();\n");
        h.append("  var pcc=cs.getPropertyValue('--pc').trim();\n");
        h.append("  for(var ei=0;ei<S.e.length;ei++){\n");
        h.append("    var ed=S.e[ei],es=S.n[ed.s],et=S.n[ed.t],col=ec,lw=1;\n");
        h.append("    if(ed.tp==='r')col=rcc;else if(ed.tp==='w')col=wcc;\n");
        h.append("    if(S.sel){if(es.id===S.sel){col=ed.tp==='r'?rcc:ed.tp==='w'?wcc:occ;lw=2}else if(et.id===S.sel){col=ed.tp==='r'?rcc:ed.tp==='w'?wcc:icc;lw=2}else{lw=0.3}}\n");
        h.append("    else if(S.hov&&(es.id===S.hov||et.id===S.hov)){col=ehi;lw=1.5}\n");
        // Highlight path edges
        h.append("    if(S.pathNodes[es.id]&&S.pathNodes[et.id]&&Math.abs(S.pathNodes[es.id]-S.pathNodes[et.id])===1){col=pcc;lw=3}\n");
        h.append("    cx.beginPath();\n");
        h.append("    if(ed.tp!=='c')cx.setLineDash([4/S.zm,3/S.zm]);else cx.setLineDash([]);\n");
        h.append("    cx.moveTo(es.x,es.y);cx.lineTo(et.x,et.y);cx.strokeStyle=col;cx.lineWidth=lw/S.zm;cx.stroke();cx.setLineDash([]);\n");
        h.append("    var an=Math.atan2(et.y-es.y,et.x-es.x),al=7/S.zm,amx=(es.x+et.x)/2,amy=(es.y+et.y)/2;\n");
        h.append("    cx.beginPath();cx.moveTo(amx+al*Math.cos(an-.4),amy+al*Math.sin(an-.4));cx.lineTo(amx,amy);cx.lineTo(amx+al*Math.cos(an+.4),amy+al*Math.sin(an+.4));cx.strokeStyle=col;cx.lineWidth=lw/S.zm;cx.stroke();\n");
        h.append("  }\n");
        h.append("  var tc=cs.getPropertyValue('--tx').trim(),tmc=cs.getPropertyValue('--tm').trim();\n");
        h.append("  var wr=cs.getPropertyValue('--warn').trim();\n");
        h.append("  for(var ni=0;ni<S.n.length;ni++){\n");
        h.append("    var nd=S.n[ni],isSel=nd.id===S.sel,isH=nd.id===S.hov;\n");
        h.append("    var isCn=S.sel&&(has(cM[S.sel],nd.id)||has(bM[S.sel],nd.id)||has(rM[S.sel],nd.id)||has(wM[S.sel],nd.id)||nd.id===S.sel);\n");
        h.append("    var dim=S.sel&&!isCn,nr=nd.r/S.zm;\n");
        h.append("    if(nd.f)nr*=0.7;\n");
        h.append("    if(isSel)nr*=1.6;else if(isH)nr*=1.3;\n");
        // Complexity-based sizing
        h.append("    var mi=M[nd.id];if(S.cx&&mi&&mi.cx>1){nr*=Math.min(2.4,1+(mi.cx-1)*0.15)}\n");
        h.append("    var nc=cc(S.pk?(nd.pk||nd.cl):nd.cl);\n");
        // Dead code coloring
        h.append("    var isDead=!nd.f&&(!bM[nd.id]||sz(bM[nd.id])===0)&&nd.id.indexOf('<init>')<0&&nd.id.indexOf('<clinit>')<0&&nd.id.indexOf('main')<0;\n");
        h.append("    if(S.dead&&isDead){nc=icc}\n");
        h.append("    if(S.pathNodes[nd.id]!==undefined){nc=pcc;nr*=1.4}\n");
        h.append("    else if(S.impactNodes[nd.id]){nr*=1.2}\n");
        h.append("    if(nd.f){cx.beginPath();cx.rect(nd.x-nr,nd.y-nr,nr*2,nr*2);cx.fillStyle=dim?(nc+'40'):nc;cx.fill();if(isSel||isH){cx.strokeStyle=nc;cx.lineWidth=2/S.zm;cx.stroke()}}\n");
        h.append("    else{cx.beginPath();cx.arc(nd.x,nd.y,nr,0,Math.PI*2);cx.fillStyle=dim?(nc+'40'):nc;cx.fill();if(isSel||isH||S.impactNodes[nd.id]){cx.strokeStyle=nc;cx.lineWidth=2/S.zm;cx.stroke()}}\n");
        h.append("    S.n[ni]._nr=nr;S.n[ni]._nc=nc;S.n[ni]._dim=dim;\n");
        h.append("  }\n");
        // Cluster labels: class name (or package name in Packages mode) drawn above each cluster centroid
        h.append("  var font=cs.getPropertyValue('--mo').trim();\n");
        h.append("  var clusters={};\n");
        // Only cluster nodes that belong to a KNOWN class (defined in scanned files)
        h.append("  var knownClasses={};for(var kk in PKG)knownClasses[kk]=1;\n");
        h.append("  for(var ni=0;ni<S.n.length;ni++){var nd=S.n[ni];if(nd.f)continue;\n");
        h.append("    var key=S.pk?(nd.pk||nd.cl):nd.cl;if(!key)continue;\n");
        h.append("    if(!S.pk&&!knownClasses[nd.cl])continue;\n");
        h.append("    if(!clusters[key])clusters[key]={x:0,y:0,minY:1e9,maxX:-1e9,minX:1e9,n:0};\n");
        h.append("    var c=clusters[key];c.x+=nd.x;c.y+=nd.y;c.n++;\n");
        h.append("    if(nd.y<c.minY)c.minY=nd.y;if(nd.x>c.maxX)c.maxX=nd.x;if(nd.x<c.minX)c.minX=nd.x}\n");
        h.append("  var clFs=Math.max(10,Math.min(120,18/S.zm));\n");
        h.append("  cx.font='700 '+clFs+'px '+font;cx.textAlign='center';cx.textBaseline='top';\n");
        h.append("  var clusterRects=[];\n");
        h.append("  for(var key in clusters){var c=clusters[key];if(c.n<2)continue;c.x/=c.n;c.y/=c.n;\n");
        h.append("    var clbl=key;\n");
        h.append("    var d=clbl.lastIndexOf('.');if(d>=0&&S.pk)clbl='['+clbl.substring(d+1)+']';\n");
        h.append("    var col=cc(key);\n");
        h.append("    var lx=(c.minX+c.maxX)/2,ly=c.minY-clFs-6/S.zm;\n");
        h.append("    var tw=cx.measureText(clbl).width,pad=5/S.zm;\n");
        h.append("    cx.globalAlpha=0.9;cx.fillStyle=cs.getPropertyValue('--bg-p').trim();\n");
        h.append("    cx.fillRect(lx-tw/2-pad,ly-pad,tw+pad*2,clFs+pad*2);\n");
        h.append("    cx.globalAlpha=1;cx.fillStyle=col;cx.fillText(clbl,lx,ly);\n");
        h.append("    clusterRects.push({x:lx-tw/2-pad,y:ly-pad,w:tw+pad*2,h:clFs+pad*2});\n");
        h.append("  }\n");
        // Second pass: individual labels with collision detection + hard cap
        h.append("  var lbs=[];\n");
        h.append("  var showAll=S.zm>=1.2;\n");
        h.append("  for(var ni=0;ni<S.n.length;ni++){\n");
        h.append("    var nd=S.n[ni],isSel=nd.id===S.sel,isH=nd.id===S.hov;\n");
        h.append("    var mi=M[nd.id],cxV=mi?mi.cx:1;\n");
        h.append("    var isHovClass=S.hov&&ncl(S.hov)===nd.cl;\n");
        h.append("    var pri=isSel?1000:isH?900:S.root===nd.id?950:S.pathNodes[nd.id]!==undefined?800:S.impactNodes[nd.id]?700:isHovClass?600:cxV*5+(bM[nd.id]?sz(bM[nd.id]):0);\n");
        h.append("    var force=isSel||isH||S.pathNodes[nd.id]!==undefined||S.root===nd.id;\n");
        h.append("    if(S.zm<0.7&&!force&&!isHovClass)continue;\n");
        h.append("    var lb;if(nd.id.indexOf('<init>')>=0){var ci=nd.id.indexOf('.');lb=ci>0?nd.id.substring(0,ci)+'()':'new()'}\n");
        h.append("    else if(nd.id.indexOf('<clinit>')>=0){var ci=nd.id.indexOf('.');lb=ci>0?nd.id.substring(0,ci)+'.static':'static'}\n");
        h.append("    else{lb=nd.id.indexOf('(')>0?nd.id.substring(nd.id.lastIndexOf('.',nd.id.indexOf('('))+1,nd.id.indexOf('(')):nd.id.indexOf('.')>0?nd.id.substring(nd.id.lastIndexOf('.')+1):nd.id}\n");
        h.append("    var fs=isSel||isH?Math.max(11,12/S.zm):Math.max(9,10/S.zm);\n");
        h.append("    cx.font=(nd.f?'italic ':'')+'500 '+fs+'px '+font;\n");
        h.append("    var tw=cx.measureText(lb).width;\n");
        h.append("    var nr=nd._nr||6/S.zm;\n");
        h.append("    var lx=nd.x-tw/2,ly=nd.y+nr+3/S.zm,lw=tw,lh=fs;\n");
        h.append("    lbs.push({nd:nd,lb:lb,fs:fs,force:force,pri:pri,x:lx,y:ly,w:lw,h:lh,italic:nd.f,dim:nd._dim,hi:isHovClass});\n");
        h.append("  }\n");
        h.append("  lbs.sort(function(a,b){return b.pri-a.pri});\n");
        // Hard cap: at low zoom limit total labels to ~20; at high zoom up to 60. Force + hover-class always shown.
        h.append("  var maxLabels=S.zm<0.7?5:S.zm<1.2?Math.round(10+S.zm*15):Math.round(25+S.zm*20);\n");
        h.append("  var buf=Math.max(4,10/S.zm),drawn=clusterRects.slice(),shownCnt=0;\n");
        h.append("  for(var li=0;li<lbs.length;li++){var L=lbs[li],ok=true;\n");
        h.append("    var alwaysShow=L.force||L.hi;\n");
        h.append("    if(!alwaysShow&&shownCnt>=maxLabels)continue;\n");
        h.append("    for(var di=0;di<drawn.length;di++){var D=drawn[di];if(L.x<D.x+D.w+buf&&L.x+L.w+buf>D.x&&L.y<D.y+D.h+buf&&L.y+L.h+buf>D.y){ok=false;break}}\n");
        h.append("    if(!ok&&!alwaysShow)continue;\n");
        h.append("    cx.font=(L.italic?'italic ':'')+(alwaysShow?'600 ':'500 ')+L.fs+'px '+font;\n");
        h.append("    cx.textAlign='center';cx.textBaseline='top';\n");
        h.append("    var pad=2/S.zm;cx.fillStyle=cs.getPropertyValue('--bg').trim();cx.globalAlpha=alwaysShow?0.92:0.72;cx.fillRect(L.x-pad,L.y-pad,L.w+pad*2,L.h+pad*2);cx.globalAlpha=1;\n");
        h.append("    cx.fillStyle=L.dim?tmc:tc;\n");
        h.append("    cx.fillText(L.lb,L.nd.x,L.y);\n");
        h.append("    drawn.push(L);shownCnt++;\n");
        h.append("  }\n");
        h.append("  cx.textBaseline='alphabetic';\n");
        h.append("  cx.restore();renMM();\n");
        h.append("}\n");
        // Minimap
        h.append("function renMM(){var mw=150,mh=100;mx.clearRect(0,0,mw,mh);if(!S.n.length)return;\n");
        h.append("  var x1=1e9,y1=1e9,x2=-1e9,y2=-1e9;for(i=0;i<S.n.length;i++){var nd=S.n[i];if(nd.x<x1)x1=nd.x;if(nd.y<y1)y1=nd.y;if(nd.x>x2)x2=nd.x;if(nd.y>y2)y2=nd.y}\n");
        h.append("  x1-=20;y1-=20;x2+=20;y2+=20;var sc=Math.min(mw/(x2-x1||1),mh/(y2-y1||1));\n");
        h.append("  var cs=getComputedStyle(document.documentElement);mx.fillStyle=cs.getPropertyValue('--cb').trim();mx.fillRect(0,0,mw,mh);\n");
        h.append("  for(i=0;i<S.n.length;i++){var nd=S.n[i];mx.beginPath();mx.arc((nd.x-x1)*sc,(nd.y-y1)*sc,1.5,0,Math.PI*2);mx.fillStyle=cc(S.pk?(nd.pk||nd.cl):nd.cl);mx.fill()}\n");
        h.append("  var dpr=devicePixelRatio||1;mx.strokeStyle=cs.getPropertyValue('--ac').trim();mx.lineWidth=1;\n");
        h.append("  mx.strokeRect((-S.px/S.zm-x1)*sc,(-S.py/S.zm-y1)*sc,(cv.width/dpr/S.zm)*sc,(cv.height/dpr/S.zm)*sc);\n");
        h.append("}\n");
        // Canvas events
        h.append("function rsz(){var dpr=devicePixelRatio||1,r=cv.parentElement.getBoundingClientRect();cv.width=r.width*dpr;cv.height=r.height*dpr;cv.style.width=r.width+'px';cv.style.height=r.height+'px';ren()}\n");
        h.append("window.addEventListener('resize',rsz);\n");
        h.append("function hit(px,py){var wx=(px-S.px)/S.zm,wy=(py-S.py)/S.zm,best=null,bd=1e9;for(var ni=0;ni<S.n.length;ni++){var nd=S.n[ni],dx=nd.x-wx,dy=nd.y-wy,d=Math.sqrt(dx*dx+dy*dy),hr=Math.max(nd.r/S.zm,12/S.zm);if(d<hr&&d<bd){best=nd;bd=d}}return best}\n");
        h.append("var mdn=null;\n");
        h.append("cv.addEventListener('mousedown',function(e){var r=cv.getBoundingClientRect(),px=e.clientX-r.left,py=e.clientY-r.top;mdn=hit(px,py);dp={x:e.clientX,y:e.clientY};lm={x:e.clientX,y:e.clientY};if(!mdn)S.pn=true});\n");
        h.append("cv.addEventListener('mousemove',function(e){var r=cv.getBoundingClientRect(),px=e.clientX-r.left,py=e.clientY-r.top;\n");
        h.append("  if(mdn&&!S.dr){var mdx=Math.abs(e.clientX-dp.x),mdy=Math.abs(e.clientY-dp.y);if(mdx>5||mdy>5){S.dr=mdn;S.tx=mdn.x;S.ty=mdn.y;PH.cool=0.3;startPh()}}\n");
        h.append("  if(S.dr){S.tx=(px-S.px)/S.zm;S.ty=(py-S.py)/S.zm;if(!PH.run)startPh(0.3)}\n");
        h.append("  else if(S.pn){S.px+=e.clientX-lm.x;S.py+=e.clientY-lm.y;lm={x:e.clientX,y:e.clientY};ren()}\n");
        h.append("  else{var nd=hit(px,py),prev=S.hov;S.hov=nd?nd.id:null;if(prev!==S.hov)ren();var tt=$('#tt');if(nd){tt.textContent=nd.id;tt.style.display='block';tt.style.left=(e.clientX+12)+'px';tt.style.top=(e.clientY-8)+'px';cv.style.cursor='pointer'}else{tt.style.display='none';cv.style.cursor='grab'}}\n");
        h.append("});\n");
        h.append("cv.addEventListener('mouseup',function(e){var dx=Math.abs(e.clientX-dp.x),dy=Math.abs(e.clientY-dp.y);\n");
        h.append("  if(dx<5&&dy<5){if(mdn){if(S.pickPath){pickPathB(mdn.id)}else{sel(mdn.id)}}else if(!S.pickPath){sel(null)}}\n");
        h.append("  S.dr=null;mdn=null;S.pn=false});\n");
        h.append("cv.addEventListener('wheel',function(e){e.preventDefault();var r=cv.getBoundingClientRect(),px=e.clientX-r.left,py=e.clientY-r.top,oz=S.zm;S.zm=Math.max(0.1,Math.min(5,S.zm*(e.deltaY>0?0.9:1.1)));S.px=px-(px-S.px)*(S.zm/oz);S.py=py-(py-S.py)*(S.zm/oz);$('#zl').textContent=Math.round(S.zm*100)+'%';ren()},{passive:false});\n");
        h.append("cv.addEventListener('mouseleave',function(){$('#tt').style.display='none';if(S.hov){S.hov=null;ren()}});\n");
        // Select
        h.append("function sel(id){S.sel=id;ren();var items=document.querySelectorAll('.mi');for(i=0;i<items.length;i++)items[i].className=items[i].className.replace(' sel','')+(items[i].getAttribute('data-id')===id?' sel':'');\n");
        h.append("  if(id){$('#a').className='';detail(id)}else{$('#a').className='dc'}setTimeout(rsz,20)}\n");
        h.append("function esc(s){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/\"/g,'&quot;')}\n");
        // Insert <wbr> hints at word boundaries: after / . _ ( and between camelCase transitions
        h.append("function wbr(s){return esc(s).replace(/([\\/._(,])/g,'$1<wbr>').replace(/([a-z0-9])([A-Z])/g,'$1<wbr>$2')}\n");
        // Copy helper
        h.append("function copyText(t){try{navigator.clipboard.writeText(t).then(function(){toast('Copied: '+t)},function(){fbCopy(t)})}catch(e){fbCopy(t)}}\n");
        h.append("function fbCopy(t){var ta=document.createElement('textarea');ta.value=t;document.body.appendChild(ta);ta.select();try{document.execCommand('copy');toast('Copied: '+t)}catch(e){toast('Copy failed')}document.body.removeChild(ta)}\n");
        // Open in VS Code (or fallback editor per preference)
        h.append("function editorPref(){try{return localStorage.getItem('cm_editor')||'vscode'}catch(e){return 'vscode'}}\n");
        h.append("function encPath(p){return p.split('/').map(encodeURIComponent).join('/')}\n");
        h.append("function editorUrl(pref,abs,line){var enc=encPath(abs);\n");
        h.append("  if(pref==='vscode')return 'vscode://file/'+enc+':'+line;\n");
        h.append("  if(pref==='vscode-insiders')return 'vscode-insiders://file/'+enc+':'+line;\n");
        h.append("  if(pref==='idea')return 'idea://open?file='+encodeURIComponent(abs)+'&line='+line;\n");
        h.append("  if(pref==='cursor')return 'cursor://file/'+enc+':'+line;\n");
        h.append("  return 'vscode://file/'+enc+':'+line;\n");
        h.append("}\n");
        h.append("function openInEditor(fileRel,line,e){\n");
        h.append("  var pref=editorPref();\n");
        h.append("  if(pref==='copy'||(e&&(e.shiftKey||e.ctrlKey||e.metaKey))){copyText(fileRel+':'+line);return}\n");
        h.append("  var abs=(window.__ROOT||'')+'/'+fileRel;\n");
        h.append("  var url=editorUrl(pref,abs,line);\n");
        h.append("  try{window.location.href=url;toast('Opening: '+fileRel+':'+line)}\n");
        h.append("  catch(err){copyText(fileRel+':'+line);toast('Editor protocol failed, copied to clipboard')}\n");
        h.append("}\n");
        // Detail
        h.append("function detail(id){\n");
        h.append("  $('#dn').innerHTML=wbr(id);$('#dn').title=id;\n");
        h.append("  var mi=M[id],cite='';\n");
        h.append("  if(mi&&mi.f){cite=mi.f+':'+mi.l;$('#dcite').textContent='\\uD83D\\uDCCD '+cite+' (open in editor)';$('#dcite').onclick=function(e){openInEditor(mi.f,mi.l,e)}}\n");
        h.append("  else if(F[id]){var _f=F[id].f,_l=F[id].l;cite=_f+':'+_l;$('#dcite').textContent='\\uD83D\\uDCCD '+cite;$('#dcite').onclick=function(e){openInEditor(_f,_l,e)}}\n");
        h.append("  else{$('#dcite').textContent='';$('#dcite').onclick=null}\n");
        // Meta
        h.append("  var meta='';if(mi){meta+='<span>LOC:<b> '+(mi.e-mi.l+1)+'</b></span>';meta+='<span>Cyclomatic:<b> '+mi.cx+'</b></span>';\n");
        h.append("    var pk=pkgOf(id);if(pk)meta+='<span>pkg:<b> '+esc(pk)+'</b></span>'}\n");
        h.append("  else if(F[id]){meta+='<span>Field</span>';var pk=pkgOf(id);if(pk)meta+='<span>pkg:<b> '+esc(pk)+'</b></span>'}\n");
        h.append("  $('#pmeta').innerHTML=meta;\n");
        // By receiver -- group calls by their receiver (param / local / this / external)
        h.append("  var recv={};\n");
        h.append("  if(mi){\n");
        h.append("    for(j=0;j<mi.p.length;j++){var pn=mi.p[j][0],pt=mi.p[j][1];recv[pn]={type:pt,src:'param',calls:[]}}\n");
        h.append("    for(j=0;j<mi.lv.length;j++){var ln=mi.lv[j][0],lt=mi.lv[j][1];if(!recv[ln])recv[ln]={type:lt,src:'local',calls:[]}}\n");
        h.append("    for(j=0;j<mi.c.length;j++){var tar=mi.c[j][0],cl=mi.c[j][1];var dt=tar.indexOf('.');if(dt<0)continue;\n");
        h.append("      var scp=tar.substring(0,dt),mn=tar.substring(dt+1);\n");
        h.append("      if(!recv[scp]){var srcC='external';if(scp===ncl(id))srcC='self';else if(scp==='super')srcC='super';\n");
        h.append("        recv[scp]={type:'',src:srcC,calls:[]}}\n");
        h.append("      recv[scp].calls.push([mn,cl,tar])}\n");
        h.append("  }\n");
        h.append("  var recvNames=[];for(var rk in recv)if(recv[rk].calls.length>0)recvNames.push(rk);\n");
        h.append("  recvNames.sort(function(a,b){var oa={param:0,local:1,self:2,super:3,external:4};return (oa[recv[a].src]||9)-(oa[recv[b].src]||9)||recv[b].calls.length-recv[a].calls.length});\n");
        h.append("  var htm='<div class=\"dg\"><div class=\"dl\"><span class=\"dt\" style=\"background:var(--pc)\"></span>By receiver ('+recvNames.length+')</div>';\n");
        h.append("  if(!recvNames.length)htm+='<div class=\"de\">No receivers</div>';\n");
        h.append("  else for(var ri=0;ri<recvNames.length;ri++){var rn=recvNames[ri],r=recv[rn];\n");
        h.append("    htm+='<div class=\"rcv\"><span class=\"rn\">'+esc(rn)+'</span>';\n");
        h.append("    if(r.type)htm+='<span class=\"rtyp\">: '+esc(r.type)+'</span>';\n");
        h.append("    htm+='<span class=\"rsrc\">'+r.src+'</span><span class=\"rct\">'+r.calls.length+'</span></div>';\n");
        h.append("    for(var ci=0;ci<r.calls.length;ci++){var cc2=r.calls[ci],fl2=mi.f+':'+cc2[1];\n");
        h.append("      htm+='<div class=\"di\" style=\"padding-left:20px\"><span class=\"dn\" data-j=\"'+esc(cc2[2])+'\">.'+esc(cc2[0])+'()</span><span class=\"cite\" data-c=\"'+esc(fl2)+'\">'+cc2[1]+'</span></div>'}\n");
        h.append("  }\n");
        h.append("  htm+='</div>';\n");
        // Calls (flat list -- keep as secondary view)
        h.append("  htm+='<div class=\"dg\"><div class=\"dl\"><span class=\"dt o\"></span>All calls ('+ (mi?mi.c.length:0) +')</div>';\n");
        h.append("  if(!mi||!mi.c.length)htm+='<div class=\"de\">No outbound calls</div>';\n");
        h.append("  else for(j=0;j<mi.c.length;j++){var t=mi.c[j][0],l=mi.c[j][1],fl=mi.f+':'+l;htm+='<div class=\"di\"><span class=\"dn\" data-j=\"'+esc(t)+'\">'+wbr(t)+'</span><span class=\"cite\" data-c=\"'+esc(fl)+'\">'+wbr(fl)+'</span></div>'}\n");
        h.append("  htm+='</div>';\n");
        // Called by
        h.append("  var ib=bM[id]?ks(bM[id]):[];\n");
        h.append("  htm+='<div class=\"dg\"><div class=\"dl\"><span class=\"dt i\"></span>Called by ('+ib.length+')</div>';\n");
        h.append("  if(!ib.length)htm+='<div class=\"de\">Entry point or unresolved</div>';\n");
        h.append("  else for(j=0;j<ib.length;j++){var caller=ib[j],ln=bM[id][caller],cm=M[caller],fl=(cm?cm.f:'?')+':'+ln;htm+='<div class=\"di\"><span class=\"dn\" data-j=\"'+esc(caller)+'\">'+wbr(caller)+'</span><span class=\"cite\" data-c=\"'+esc(fl)+'\">'+wbr(fl)+'</span></div>'}\n");
        h.append("  htm+='</div>';\n");
        // Reads
        h.append("  htm+='<div class=\"dg\"><div class=\"dl\"><span class=\"dt r\"></span>Reads fields ('+ (mi?mi.r.length:0) +')</div>';\n");
        h.append("  if(!mi||!mi.r.length)htm+='<div class=\"de\">No field reads</div>';\n");
        h.append("  else for(j=0;j<mi.r.length;j++){var t=mi.r[j][0],l=mi.r[j][1],fl=mi.f+':'+l;htm+='<div class=\"di\"><span class=\"dn\" data-j=\"'+esc(t)+'\">'+wbr(t)+'</span><span class=\"cite\" data-c=\"'+esc(fl)+'\">'+wbr(fl)+'</span></div>'}\n");
        h.append("  htm+='</div>';\n");
        // Writes
        h.append("  htm+='<div class=\"dg\"><div class=\"dl\"><span class=\"dt w\"></span>Writes fields ('+ (mi?mi.w.length:0) +')</div>';\n");
        h.append("  if(!mi||!mi.w.length)htm+='<div class=\"de\">No field writes</div>';\n");
        h.append("  else for(j=0;j<mi.w.length;j++){var t=mi.w[j][0],l=mi.w[j][1],fl=mi.f+':'+l;htm+='<div class=\"di\"><span class=\"dn\" data-j=\"'+esc(t)+'\">'+wbr(t)+'</span><span class=\"cite\" data-c=\"'+esc(fl)+'\">'+wbr(fl)+'</span></div>'}\n");
        h.append("  htm+='</div>';\n");
        h.append("  $('#dc').innerHTML=htm;\n");
        h.append("  var ds=document.querySelectorAll('#dc .dn');for(j=0;j<ds.length;j++)ds[j].addEventListener('click',function(){var t=this.getAttribute('data-j');jumpTo(t)});\n");
        h.append("  var cs=document.querySelectorAll('#dc .cite');for(j=0;j<cs.length;j++){cs[j].title='Click: open in editor. Shift/Ctrl+Click: copy';cs[j].addEventListener('click',function(e){var v=this.getAttribute('data-c'),ci=v.lastIndexOf(':');if(ci>0)openInEditor(v.substring(0,ci),v.substring(ci+1),e);else copyText(v)})}\n");
        h.append("}\n");
        h.append("function jumpTo(t){for(var ni=0;ni<S.n.length;ni++){if(S.n[ni].id===t){panTo(S.n[ni]);sel(t);return}}toast('Node not visible (may be field-only)')}\n");
        h.append("function panTo(nd){var dpr=devicePixelRatio||1;S.px=cv.width/dpr/2-nd.x*S.zm;S.py=cv.height/dpr/2-nd.y*S.zm;ren()}\n");
        // UI updates
        h.append("function updFL(f){var fl=$('#fls');fl.innerHTML='';var q=(f||'').toLowerCase(),shown=0;\n");
        h.append("  for(i=0;i<FILES.length;i++){if(q&&FILES[i].toLowerCase().indexOf(q)<0)continue;\n");
        h.append("    var d=document.createElement('div');d.className='fi'+(S.fileFocus===FILES[i]?' actv':'');d.innerHTML='<span class=\"ftx\">'+wbr(FILES[i])+'</span>';d.setAttribute('data-f',FILES[i]);d.title=FILES[i];\n");
        h.append("    d.addEventListener('click',(function(fn){return function(){toggleFileFocus(fn)}})(FILES[i]));\n");
        h.append("    fl.appendChild(d);shown++;\n");
        h.append("  }$('#fc').textContent=shown}\n");
        h.append("function updUI(){updFL($('#fi')?$('#fi').value:'');updML($('#si')?$('#si').value:'');var fc=sz(F);\n");
        h.append("  var stt=sz(M)+' methods / '+fc+' fields / '+CI+' classes';\n");
        h.append("  if(S.fileFocus)stt='Focused: '+S.fileFocus+' ('+S.n.length+' visible nodes)';\n");
        h.append("  if(S.root)stt='Root: '+S.root+' ('+S.rootDir+', '+S.n.length+' nodes)';\n");
        h.append("  $('#st').textContent=stt;\n");
        h.append("}\n");
        h.append("function toggleFileFocus(fn){if(S.fileFocus===fn)S.fileFocus=null;else S.fileFocus=fn;clearOverlay();sel(null);build();toast(S.fileFocus?'Focused: '+fn:'File filter cleared')}\n");
        h.append("function updML(f){var ls=$('#mls');ls.innerHTML='';var fl=(f||'').toLowerCase(),sr=ks(M),sh=0,maxCx=1;for(i=0;i<sr.length;i++){if(M[sr[i]].cx>maxCx)maxCx=M[sr[i]].cx}\n");
        // Build visible set: if S.n populated by build(), only show those; else show all
        h.append("  var visible={};if(S.n&&S.n.length){for(i=0;i<S.n.length;i++)visible[S.n[i].id]=1}\n");
        h.append("  var useV=S.n&&S.n.length&&(S.fileFocus||S.sf);\n");
        h.append("  for(var mi2=0;mi2<sr.length;mi2++){var m=sr[mi2];if(fl&&m.toLowerCase().indexOf(fl)<0)continue;\n");
        h.append("    if(useV&&!visible[m])continue;\n");
        h.append("    var isDead=(!bM[m]||sz(bM[m])===0)&&m.indexOf('<init>')<0&&m.indexOf('<clinit>')<0&&m.indexOf('main')<0;\n");
        h.append("    var cxHi=M[m].cx>=Math.max(4,maxCx*0.6);\n");
        h.append("    var el=document.createElement('div');el.className='mi'+(m===S.sel?' sel':'')+(isDead?' dead':'')+(cxHi?' cx-hi':'');el.setAttribute('data-id',m);\n");
        h.append("    el.innerHTML='<span class=\"cd\" style=\"background:'+cc(S.pk?(pkgOf(m)||ncl(m)):ncl(m))+'\"></span><span class=\"mn\" title=\"'+esc(m)+'\">'+wbr(m)+'</span><span class=\"cx\">'+M[m].cx+'</span>';\n");
        h.append("    el.addEventListener('click',(function(mm){return function(){jumpTo(mm)}})(m));\n");
        h.append("    ls.appendChild(el);sh++;\n");
        h.append("  }$('#mc').textContent=sh}\n");
        // Fit
        h.append("function fitV(){if(!S.n.length)return;var x1=1e9,y1=1e9,x2=-1e9,y2=-1e9;for(i=0;i<S.n.length;i++){var nd=S.n[i];if(nd.x<x1)x1=nd.x;if(nd.y<y1)y1=nd.y;if(nd.x>x2)x2=nd.x;if(nd.y>y2)y2=nd.y}\n");
        h.append("  var dpr=devicePixelRatio||1,cw=Math.max(200,cv.width/dpr),ch=Math.max(200,cv.height/dpr),pd=40;\n");
        h.append("  var zx=(cw-pd*2)/Math.max(50,x2-x1),zy=(ch-pd*2)/Math.max(50,y2-y1);\n");
        h.append("  S.zm=Math.max(0.1,Math.min(zx,zy,2));\n");
        h.append("  S.px=cw/2-((x1+x2)/2)*S.zm;S.py=ch/2-((y1+y2)/2)*S.zm;$('#zl').textContent=Math.round(S.zm*100)+'%';ren()}\n");
        // Path finding (BFS)
        h.append("function findPath(a,b){var q=[[a]],seen={};seen[a]=1;while(q.length){var pth=q.shift(),last=pth[pth.length-1];if(last===b)return pth;var nb=cM[last]||{};for(var t in nb){if(!seen[t]){seen[t]=1;q.push(pth.concat([t]))}}}return null}\n");
        h.append("function pickPathB(id){if(!S.pathA){S.pathA=id;$('#sx2').textContent='Pick target for path from '+id;toast('Now click target');return}\n");
        h.append("  var pth=findPath(S.pathA,id);if(!pth){toast('No path from '+S.pathA+' to '+id);S.pathA=null;S.pickPath=false;$('#bpath').className='b';$('#sx2').textContent='Ready';return}\n");
        h.append("  S.pathNodes={};for(var pi=0;pi<pth.length;pi++)S.pathNodes[pth[pi]]=pi;\n");
        h.append("  var html='<b>Path ('+(pth.length-1)+' hops)</b><span class=\"pfx\" id=\"pfx\">&times;</span><br>';\n");
        h.append("  for(var pi=0;pi<pth.length;pi++){var m=pth[pi],mi2=M[m],ln=pi>0?cM[pth[pi-1]][m]:mi2?mi2.l:0,fl=mi2?mi2.f+':'+ln:'';html+='<div class=\"pfr\">'+(pi+1)+'. <span class=\"pfa\" data-j=\"'+esc(m)+'\">'+esc(m)+'</span>'+(fl?' <span style=\"color:var(--tm)\">('+esc(fl)+')</span>':'')+'</div>'}\n");
        h.append("  $('#pf').innerHTML=html;$('#pf').className='v';\n");
        h.append("  var as=$('#pf').querySelectorAll('.pfa');for(var ai=0;ai<as.length;ai++)as[ai].addEventListener('click',function(){jumpTo(this.getAttribute('data-j'))});\n");
        h.append("  $('#pfx').addEventListener('click',function(){clearOverlay()});\n");
        h.append("  S.pathA=null;S.pickPath=false;$('#bpath').className='b';$('#sx2').textContent='Path shown';ren()}\n");
        // Impact analysis
        h.append("function impact(id){var seen={},q=[id];seen[id]=1;while(q.length){var m=q.shift(),cb=bM[m]||{};for(var c in cb){if(!seen[c]){seen[c]=1;q.push(c)}}}delete seen[id];S.impactNodes=seen;\n");
        h.append("  var n=sz(seen);toast('Impact: '+n+' method(s) transitively depend on this');ren()}\n");
        h.append("function clearOverlay(){S.pathNodes={};S.impactNodes={};S.pathA=null;S.pickPath=false;S.root=null;S.rootLevels={};S.rootDir='out';$('#bpath').className='b';$('#broot').className='b';$('#brootin').className='b';$('#pf').className='';$('#sx2').textContent='Ready';build()}\n");
        h.append("function setRoot(id,dir){S.root=id;S.rootDir=dir||'out';S.rootLevels={};clearOverlayLite();build();toast((dir==='in'?'Callers of ':'Callees of ')+id)}\n");
        h.append("function clearOverlayLite(){S.pathNodes={};S.impactNodes={};S.pathA=null;S.pickPath=false;$('#bpath').className='b';$('#pf').className=''}\n");
        // Toolbar
        h.append("$('#bla').addEventListener('click',function(){if(!S.n.length)return;var dpr=devicePixelRatio||1,cxx=cv.width/2/dpr,cyy=cv.height/2/dpr;var sp=Math.max(Math.min(cxx,cyy)*0.7,Math.sqrt(S.n.length)*35);for(i=0;i<S.n.length;i++){var a=2*Math.PI*i/S.n.length;S.n[i].x=cxx+sp*Math.cos(a)+(Math.random()-.5)*80;S.n[i].y=cyy+sp*Math.sin(a)+(Math.random()-.5)*80;S.n[i].vx=0;S.n[i].vy=0}PH.run=false;cancelAnimationFrame(PH.tid);startPh(1.0)});\n");
        h.append("$('#bfi').addEventListener('click',fitV);\n");
        h.append("$('#blg').addEventListener('click',function(){var l=$('#lg');l.className=l.className.indexOf('v')>=0?'':'v'});\n");
        h.append("$('#bsf').addEventListener('click',function(){S.sf=!S.sf;this.className=S.sf?'b on':'b';build()});\n");
        h.append("$('#bgr').addEventListener('click',function(){S.grouped=!S.grouped;this.className=S.grouped?'b on':'b';build()});\n");
        h.append("$('#bpk').addEventListener('click',function(){S.pk=!S.pk;this.className=S.pk?'b on':'b';CM={};CI=0;PH.cool=0.5;startPh();updML($('#si').value)});\n");
        h.append("$('#bdc').addEventListener('click',function(){S.dead=!S.dead;this.className=S.dead?'b on':'b';ren()});\n");
        h.append("$('#bcx').addEventListener('click',function(){S.cx=!S.cx;this.className=S.cx?'b on':'b';ren()});\n");
        h.append("$('#bpath').addEventListener('click',function(){if(!S.sel){toast('Select a method first');return}S.pathA=S.sel;S.pickPath=true;this.className='b on';$('#sx2').textContent='Click target node for path...';toast('Click target')});\n");
        h.append("$('#bimp').addEventListener('click',function(){if(!S.sel){toast('Select a method first');return}impact(S.sel)});\n");
        h.append("$('#broot').addEventListener('click',function(){if(!S.sel){toast('Select a method first');return}setRoot(S.sel,'out');this.className='b on';$('#brootin').className='b'});\n");
        h.append("$('#brootin').addEventListener('click',function(){if(!S.sel){toast('Select a method first');return}setRoot(S.sel,'in');this.className='b on';$('#broot').className='b'});\n");
        h.append("$('#bclr').addEventListener('click',clearOverlay);\n");
        h.append("function zmAt(f){var dpr=devicePixelRatio||1,cxx=cv.width/dpr/2,cyy=cv.height/dpr/2,oz=S.zm;S.zm=Math.max(0.1,Math.min(5,S.zm*f));S.px=cxx-(cxx-S.px)*(S.zm/oz);S.py=cyy-(cyy-S.py)*(S.zm/oz);$('#zl').textContent=Math.round(S.zm*100)+'%';ren()}\n");
        h.append("$('#bzi').addEventListener('click',function(){zmAt(1.3)});$('#bzo').addEventListener('click',function(){zmAt(0.7)});\n");
        // CSV export
        // Editor selector
        h.append("(function(){var opts=[['vscode','VS Code'],['cursor','Cursor'],['vscode-insiders','VS Code Insiders'],['idea','IntelliJ IDEA'],['copy','Copy only']];\n");
        h.append("function refresh(){var pref=editorPref();for(var i=0;i<opts.length;i++)if(opts[i][0]===pref)$('#bed').textContent='Editor: '+opts[i][1]}\n");
        h.append("refresh();$('#bed').addEventListener('click',function(){var pref=editorPref(),idx=0;for(var i=0;i<opts.length;i++)if(opts[i][0]===pref){idx=i;break}var next=opts[(idx+1)%opts.length];try{localStorage.setItem('cm_editor',next[0])}catch(e){}refresh();toast('Editor set to '+next[1])});\n");
        h.append("})();\n");
        h.append("$('#bcs').addEventListener('click',function(){if(!sz(M)){toast('Nothing to export');return}\n");
        h.append("  var csv='type,from,to,file,line\\n';for(k in M){var m=M[k];for(j=0;j<m.c.length;j++)csv+='call,'+k+','+m.c[j][0]+','+m.f+','+m.c[j][1]+'\\n';for(j=0;j<m.r.length;j++)csv+='read,'+k+','+m.r[j][0]+','+m.f+','+m.r[j][1]+'\\n';for(j=0;j<m.w.length;j++)csv+='write,'+k+','+m.w[j][0]+','+m.f+','+m.w[j][1]+'\\n'}\n");
        h.append("  var b=new Blob([csv],{type:'text/csv'}),a=document.createElement('a');a.href=URL.createObjectURL(b);a.download='callmap.csv';a.click();URL.revokeObjectURL(a.href);toast('CSV exported')});\n");
        // Theme
        h.append("$('#bth').addEventListener('click',function(){var r=document.documentElement,c=r.getAttribute('data-theme');if(c==='dark')r.setAttribute('data-theme','light');else if(c==='light')r.setAttribute('data-theme','dark');else{var dk=window.matchMedia&&window.matchMedia('(prefers-color-scheme:dark)').matches;r.setAttribute('data-theme',dk?'light':'dark')}setTimeout(ren,50)});\n");
        // Info
        h.append("$('#bin').addEventListener('click',function(){var ov=document.createElement('div');ov.className='mo';\n");
        h.append("  ov.innerHTML='<div class=\"md\"><button class=\"cl\">&times;</button>'\n");
        h.append("    +'<h2>CallMapper <span style=\"color:var(--oc)\">(zero-dep)</span></h2>'\n");
        h.append("    +'<p>Java call-graph visualizer. Single-file, no dependencies.</p>'\n");
        h.append("    +'<h2 style=\"margin-top:10px;font-size:13px\">Interaksi</h2><ul>'\n");
        h.append("    +'<li><b>Click node</b> -- pilih method, tampilkan detail</li>'\n");
        h.append("    +'<li><b>Drag node</b> -- pindah posisi</li>'\n");
        h.append("    +'<li><b>Scroll</b> -- zoom / <b>Drag empty</b> -- pan</li>'\n");
        h.append("    +'<li><b>Click citation</b> -- copy file:line ke clipboard</li>'\n");
        h.append("    +'<li><b>/</b> -- fokus search box</li>'\n");
        h.append("    +'<li><b>Esc</b> -- close detail / clear overlay</li>'\n");
        h.append("    +'</ul>'\n");
        h.append("    +'<h2 style=\"margin-top:10px;font-size:13px\">Fitur</h2><ul>'\n");
        h.append("    +'<li><b>Fields</b> -- tampilkan node field + edge read/write</li>'\n");
        h.append("    +'<li><b>Packages</b> -- group node by package</li>'\n");
        h.append("    +'<li><b>Dead</b> -- warna merah method tanpa caller</li>'\n");
        h.append("    +'<li><b>Complexity</b> -- ukuran node proporsional ke cyclomatic</li>'\n");
        h.append("    +'<li><b>Find path</b> -- cari call chain dari A ke B (pilih A, click Find path, click B)</li>'\n");
        h.append("    +'<li><b>Impact</b> -- highlight semua caller transitif</li>'\n");
        h.append("    +'</ul></div>';\n");
        h.append("  document.body.appendChild(ov);ov.querySelector('.cl').addEventListener('click',function(){ov.parentNode.removeChild(ov)});ov.addEventListener('click',function(e){if(e.target===ov)ov.parentNode.removeChild(ov)})});\n");
        // Resize sidebars
        h.append("(function(){function setup(id,side){var el=$(id),active=false,startX=0,startW=0;el.addEventListener('mousedown',function(e){active=true;startX=e.clientX;var cs=getComputedStyle(document.documentElement);startW=parseInt(cs.getPropertyValue(side==='l'?'--lw':'--rw'));el.classList.add('dr');e.preventDefault()});\n");
        h.append("document.addEventListener('mousemove',function(e){if(!active)return;var dx=e.clientX-startX,w=side==='l'?startW+dx:startW-dx;w=Math.max(120,Math.min(600,w));document.documentElement.style.setProperty(side==='l'?'--lw':'--rw',w+'px');rsz()});\n");
        h.append("document.addEventListener('mouseup',function(){if(active){active=false;el.classList.remove('dr');try{localStorage.setItem('cm_'+(side==='l'?'lw':'rw'),getComputedStyle(document.documentElement).getPropertyValue(side==='l'?'--lw':'--rw'))}catch(e){}}})}\n");
        h.append("setup('#rzl','l');setup('#rzr','r');\n");
        h.append("try{var lw=localStorage.getItem('cm_lw'),rw=localStorage.getItem('cm_rw');if(lw)document.documentElement.style.setProperty('--lw',lw);if(rw)document.documentElement.style.setProperty('--rw',rw)}catch(e){}\n");
        h.append("})();\n");
        h.append("$('#dcl').addEventListener('click',function(){sel(null);clearOverlay()});\n");
        h.append("$('#si').addEventListener('input',function(){updML(this.value)});\n");
        h.append("$('#fi').addEventListener('input',function(){updFL(this.value)});\n");
        // Vertical divider between Files and Methods
        h.append("(function(){var el=$('#vrz'),active=false,startY=0,startH=0,sb=$('#sb'),sf=document.querySelector('#sb .sf');\n");
        h.append("el.addEventListener('mousedown',function(e){active=true;startY=e.clientY;startH=sf.getBoundingClientRect().height;el.classList.add('dr');e.preventDefault()});\n");
        h.append("document.addEventListener('mousemove',function(e){if(!active)return;var dy=e.clientY-startY,h=startH+dy,sbh=sb.getBoundingClientRect().height;h=Math.max(80,Math.min(sbh-160,h));document.documentElement.style.setProperty('--fh',h+'px')});\n");
        h.append("document.addEventListener('mouseup',function(){if(active){active=false;el.classList.remove('dr');try{localStorage.setItem('cm_fh',getComputedStyle(document.documentElement).getPropertyValue('--fh'))}catch(e){}}});\n");
        h.append("try{var fh=localStorage.getItem('cm_fh');if(fh)document.documentElement.style.setProperty('--fh',fh)}catch(e){}\n");
        h.append("})();\n");
        h.append("document.addEventListener('keydown',function(e){if(e.key==='Escape'){sel(null);clearOverlay();var mo=document.querySelector('.mo');if(mo)mo.parentNode.removeChild(mo)}if(e.key==='/'&&document.activeElement!==$('#si')){e.preventDefault();$('#si').focus()}});\n");
        h.append("function toast(m){var el=document.querySelector('.toast');if(!el){el=document.createElement('div');el.className='toast';document.body.appendChild(el)}el.textContent=m;el.className='toast v';clearTimeout(el._t);el._t=setTimeout(function(){el.className='toast'},2500)}\n");
        h.append("rsz();build();setTimeout(fitV,2000);\n");
        h.append("})();\n</script>\n");
    }
}
