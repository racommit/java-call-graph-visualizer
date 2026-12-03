# JQDIY — Java Call Graph Visualizer

A lightweight, zero-dependency Java source code analysis tool that generates interactive call graphs to help developers understand method relationships, field dependencies, and application structure.

Built with **Java**, this tool analyzes Java source files and produces an interactive HTML visualization alongside a CSV export of the discovered code relationships.

## Overview

**JQDIY** is a Java code analysis utility designed to make complex codebases easier to understand.

As software projects grow, understanding how methods interact, which components depend on one another, and where changes may have an impact becomes increasingly difficult.

JQDIY addresses this challenge by analyzing Java source code and transforming its structural relationships into an interactive call graph.

Instead of manually tracing method calls across multiple files, developers can explore the application's structure visually, inspect individual methods, and identify dependencies through an interactive interface.

![Preview](assets/preview.png)


## Features

### Java Source Code Analysis

- **Method Detection** — Identify method declarations and their corresponding source locations.
- **Method Call Tracking** — Discover relationships between methods and record call-site locations.
- **Field Access Analysis** — Distinguish between field read and write operations.
- **Constructor Analysis** — Track constructors and object initialization structures.
- **Lambda Support** — Recognize lambda expressions and their associated structures.
- **Anonymous Class Support** — Analyze anonymous class declarations.
- **Generic Type Support** — Handle Java generic declarations and related syntax.
- **Scope Tracking** — Distinguish local variables from class fields.
- **Class Hierarchy Analysis** — Identify package structures and inheritance relationships through `extends` and `implements`.

### Interactive Call Graph Visualization

The generated HTML interface provides an interactive environment for exploring code relationships.

- **Method Nodes** — Represent methods as interactive graph nodes.
- **Field Nodes** — Display fields and their access relationships.
- **Call Relationships** — Visualize outbound and inbound method calls.
- **Method Details** — Inspect method information, source locations, and dependencies.
- **Package Grouping** — Organize nodes based on their Java packages.
- **Dead Code Highlighting** — Identify methods without detected callers.
- **Complexity Visualization** — Represent method complexity through proportional node sizing.
- **Dependency Path Finding** — Discover call chains between selected methods.
- **Impact Analysis** — Highlight methods that transitively depend on a selected method.

### Interactive Controls

| Interaction | Action |
|---|---|
| Click a node | Select a method and inspect its details. |
| Drag a node | Change its position in the graph. |
| Scroll | Zoom in or out. |
| Drag empty canvas | Pan across the graph. |
| Click source citation | Copy the associated file and line reference. |
| Press `/` | Focus the search field. |
| Press `Esc` | Close details or clear overlays. |

### Export & Navigation

- **HTML Export** — Generate a standalone interactive visualization.
- **CSV Export** — Export method calls and field access relationships.
- **Source References** — Navigate code relationships using file and line information.
- **Root-Based Exploration** — Explore methods based on outgoing calls or incoming callers.

## Code Metrics

JQDIY extracts additional information to help developers understand code complexity and structure.

| Metric | Description |
|---|---|
| Lines of Code (LOC) | Number of source lines associated with a method. |
| Cyclomatic Complexity | Estimates the number of independent execution paths within a method. |
| Method Call Count | Tracks discovered method call relationships. |
| Field Reads | Identifies fields accessed by a method. |
| Field Writes | Identifies fields modified by a method. |
| Callers | Identifies methods that call a selected method. |

## How It Works

JQDIY uses a custom tokenizer and structural parser to analyze Java source files.

The analysis process can be summarized as follows:

```text
+--------------------------+
|    Java Source Project   |
|                          |
|       *.java Files       |
+--------------------------+
             |
             v
+--------------------------+
|       Tokenization       |
|                          |
| Identify identifiers,    |
| keywords, literals,      |
| and punctuation          |
+--------------------------+
             |
             v
+--------------------------+
|    Structural Parsing    |
|                          |
| Methods, fields, classes,|
| constructors, and scopes |
+--------------------------+
             |
             v
+--------------------------+
|   Relationship Analysis  |
|                          |
| Calls, reads, writes,    |
| inheritance, complexity  |
+--------------------------+
             |
             v
+--------------------------+
|     Graph Generation     |
|                          |
| Build nodes and edges    |
+--------------------------+
             |
       +-----+-----+
       |           |
       v           v
+-------------+ +-------------+
| callmap.html| | callmap.csv |
|             | |             |
| Interactive | | Relationship|
| Visualization| | Data Export |
+-------------+ +-------------+
```

## Tech Stack

| Technology | Description |
|---|---|
| Java | Core programming language and analysis engine |
| Java I/O | Source file and output handling |
| Java Collections | Storage and management of analysis data |
| HTML5 | Structure of the generated visualization |
| CSS3 | Graph interface styling |
| JavaScript | Interactive graph rendering and navigation |
| CSV | Export format for code relationships |

## Requirements

Before running the application, make sure you have:

- Java Development Kit (JDK).
- Java compiler (`javac`).
- Java Runtime Environment (`java`).
- A Java source code project to analyze.
- A modern web browser for viewing the generated visualization.

Verify your Java installation:

```bash
java -version
javac -version
```

## Getting Started

### 1. Clone the Repository

```bash
git clone https://github.com/racommit/JQDIY.git
```

Navigate to the project directory:

```bash
cd JQDIY
```

### 2. Compile the Application

Compile the main Java source file:

```bash
javac CallMapperWeb.java
```

The compilation generates the corresponding `.class` files.

### 3. Analyze a Java Project

Run the application and provide the target Java project directory:

```bash
java CallMapperWeb /path/to/your/java/project
```

For example:

```bash
java CallMapperWeb ./testproject
```

If no directory is provided, the application uses its default input directory.

### 4. View the Results

After the analysis completes, the application generates:

```text
callmap.html
callmap.csv
```

Open `callmap.html` in your preferred browser to explore the interactive call graph.

The CSV file can be opened using spreadsheet applications or processed programmatically for further analysis.

## Output Files

### callmap.html

An interactive HTML visualization containing:

- Method and field nodes.
- Method call relationships.
- Field read and write relationships.
- Package organization.
- Complexity indicators.
- Dependency path exploration.
- Impact analysis.

### callmap.csv

A structured export of discovered code relationships.

The CSV contains the following columns:

| Column | Description |
|---|---|
| `type` | Relationship type (`call`, `read`, or `write`). |
| `from` | Source method. |
| `to` | Target method or field. |
| `file` | Source file containing the relationship. |
| `line` | Source line where the relationship occurs. |

## Use Cases

JQDIY can be useful for:

- Understanding unfamiliar Java codebases.
- Exploring method dependencies in large projects.
- Identifying potentially unused methods.
- Reviewing code structure before refactoring.
- Investigating the impact of modifying a method.
- Understanding field access patterns.
- Supporting software maintenance and code reviews.
- Learning how Java applications are structured internally.

## Limitations

JQDIY uses a custom structural parser rather than a complete Java compiler.

As a result:

- Analysis accuracy depends on the parser's supported Java syntax.
- Dynamically resolved method calls may not be fully represented.
- Reflection-based dependencies cannot necessarily be identified.
- Methods without detected callers are not automatically confirmed to be unused.
- The analysis does not execute the target application.
- Results should be treated as structural insights rather than a complete runtime dependency map.

## Project Structure

```text
JQDIY/
│
├── CallMapperWeb.java
│
├── CallMapperWeb.class
├── CallMapperWeb$*.class
│
├── DecodeJar.java
│
├── testproject/
│
├── callmap.html
├── callmap.csv
├── callmap.jparser.csv
│
├── javaparser-core-3.25.10.jar
│
└── README.md
```

*Note: This is a simplified representation of the repository. Some files are generated artifacts, compiled classes, experimental parser resources, or backup files rather than required application source files.*

## Contributing

Contributions are welcome!

If you would like to improve the parser, visualization interface, or analysis capabilities:

1. Fork this repository.
2. Create a feature branch:

   ```bash
   git checkout -b feature/your-feature-name
   ```

3. Implement your changes.
4. Commit your changes:

   ```bash
   git commit -m "Add: your feature description"
   ```

5. Push your branch:

   ```bash
   git push origin feature/your-feature-name
   ```

6. Open a Pull Request.

For major changes, please open an issue first to discuss the proposed improvements.

## License

No license file is currently documented in this repository. Please contact the repository owner for licensing and usage permissions.

---

**Built with Java to make code relationships easier to understand.**
