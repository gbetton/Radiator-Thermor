#!/usr/bin/env python3
"""Turns JaCoCo XML reports into a Markdown coverage summary.

Usage: scripts/coverage-summary.py <label>=<report.xml> [<label>=<report.xml>...]

Each report gives one row of totals; the last one is also detailed by package.
CI writes the output to the job summary and to a pull request comment.
"""

import sys
import xml.etree.ElementTree as ET

USAGE = "Usage: scripts/coverage-summary.py <label>=<report.xml> [<label>=<report.xml>...]"
COUNTERS = [("LINE", "Lines"), ("BRANCH", "Branches"), ("INSTRUCTION", "Instructions")]


def counters(element):
    """Returns {type: (covered, total)} for the counters directly under element."""
    result = {}
    for counter in element.findall("counter"):
        covered = int(counter.get("covered"))
        missed = int(counter.get("missed"))
        result[counter.get("type")] = (covered, covered + missed)
    return result


def percent(counts, kind):
    covered, total = counts.get(kind, (0, 0))
    return f"{100 * covered / total:.1f} %" if total else "–"


def header(first_column):
    return [
        f"| {first_column} | " + " | ".join(label for _, label in COUNTERS) + " |",
        "| ---" + " | ---:" * len(COUNTERS) + " |",
    ]


def summary(reports):
    """reports: list of (label, report path)."""
    roots = [(label, ET.parse(path).getroot()) for label, path in reports]

    lines = ["## Test coverage", ""] + header("Tests")
    for label, root in roots:
        totals = counters(root)
        cells = []
        for kind, _ in COUNTERS:
            covered, total = totals.get(kind, (0, 0))
            cells.append(f"{percent(totals, kind)} ({covered}/{total})")
        lines.append(f"| {label} | " + " | ".join(cells) + " |")

    label, root = roots[-1]
    packages = sorted(
        (package.get("name").replace("/", "."), counters(package)) for package in root.findall("package")
    )
    if packages:
        lines += ["", f"<details><summary>By package ({label})</summary>", ""] + header("Package")
        for name, counts in packages:
            lines.append(f"| `{name}` | " + " | ".join(percent(counts, kind) for kind, _ in COUNTERS) + " |")
        lines += ["", "</details>"]
    return "\n".join(lines) + "\n"


def main(argv):
    reports = [arg.split("=", 1) for arg in argv[1:]]
    if not reports or any(len(report) != 2 or not all(report) for report in reports):
        print(USAGE, file=sys.stderr)
        return 2
    sys.stdout.write(summary(reports))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
