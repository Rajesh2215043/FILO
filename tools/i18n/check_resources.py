#!/usr/bin/env python3
"""Check default/Chinese Android text resources, with optional Git regression baseline."""

import argparse
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

RES_PATH = Path("android/app/src/main/res")
LOCALES = ("values", "values-zh")
ARRAYS = {"array", "string-array", "integer-array"}
TYPES = {"string", "plurals"} | ARRAYS
QUANTITIES = {"zero", "one", "two", "few", "many", "other"}
FORMAT = re.compile(
    r"%(?:(?P<index>[1-9][0-9]*)\$)?(?P<flags>[-#+ 0,(<]*)"
    r"(?P<width>[0-9]*)(?:\.(?P<precision>[0-9]+))?"
    r"(?P<conversion>[tT][HIklMSLNpzZsQBbhAaCYyjmdeRTrDFc]|[bBhHsScCdoxXeEfgGaA%n])"
)


@dataclass(frozen=True)
class Resource:
    key: tuple
    path: str
    element: ET.Element

    def signature(self):
        return ET.tostring(self.element, encoding="unicode").strip()


@dataclass(frozen=True)
class Issue:
    kind: str
    key: tuple
    detail: str
    fingerprint: tuple
    always_error: bool = False


def parse_resources(files):
    """files: iterable of (relative path, XML bytes)."""
    resources = {}
    issues = []
    for path, data in files:
        try:
            root = ET.fromstring(data)
        except ET.ParseError as exc:
            issues.append(Issue("xml", (path,), str(exc), (), True))
            continue
        if root.tag != "resources":
            issues.append(Issue("xml", (path,), "expected <resources>", (), True))
            continue
        for element in root:
            kind = element.get("type") if element.tag == "item" else element.tag
            if kind not in TYPES:
                continue
            name = element.get("name")
            if not name:
                issues.append(Issue("name", (path, kind), "missing name", (), True))
                continue
            # Android arrays share the R.array namespace.
            key = ("array" if kind in ARRAYS else kind, name)
            if key in resources:
                issues.append(Issue("duplicate", key,
                                    f"{path}: also defined in {resources[key].path}", (), True))
                continue
            resources[key] = Resource(key, path, element)
    return resources, issues


def body(element):
    # XML parser already decodes entities; itertext includes XLIFF argument text.
    return "".join(element.itertext())


def formatted(element):
    return element.get("formatted", "true") != "false"


def format_tokens(text):
    """Return typed argument indices, literal directives, and malformed % offsets.

    Plain percent in unformatted prose is not a format directive. A candidate
    with a space flag and string/general conversion is rejected (e.g. 100% safe).
    Android has additional escape/compile checks; this is a source-level guard.
    """
    args = Counter()
    literals = Counter()
    malformed = []
    implicit_index = 1
    previous_index = None
    cursor = 0
    while True:
        start = text.find("%", cursor)
        if start < 0:
            break
        match = FORMAT.match(text, start)
        if not match:
            malformed.append(start)
            cursor = start + 1
            continue
        flags = match["flags"]
        conv = match["conversion"]
        # A space or plus flag is not legal on these conversions.
        if (any(flag in flags for flag in (" ", "+")) and conv[0] not in "doxXeEfgGaA") or (
            " " in flags and not match["index"] and start > 0 and text[start-1].isdigit()
        ):
            malformed.append(start)
            cursor = start + 1
            continue
        cursor = match.end()
        if conv in ("%", "n"):
            if match["index"] or "<" in flags:
                malformed.append(start)
            else:
                literals[conv] += 1
            continue
        if "<" in flags:
            if previous_index is None or match["index"]:
                malformed.append(start)
                continue
            index = previous_index
        elif match["index"]:
            index = int(match["index"])
        else:
            index = implicit_index
            implicit_index += 1
        previous_index = index
        # Case changes do not change Java argument type. Preserve date suffix:
        # e.g. %tY and %ty have different semantic output.
        arg_type = ("t" + conv[1:]) if conv[0] in "tT" else conv.lower()
        args[(index, arg_type)] += 1
    return args, literals, malformed


def compare_format(default, localized, src_formatted=True, dst_formatted=True):
    source = format_tokens(default) if src_formatted else (Counter(), Counter(), [])
    target = format_tokens(localized) if dst_formatted else (Counter(), Counter(), [])
    # Neither side has an actual directive: prose literal percents are fine.
    if not any(source[:2]) and not any(target[:2]):
        # An explicit argument marker is intentional even if its conversion is invalid.
        if not ((src_formatted and re.search(r"%[0-9]+\$", default)) or
                (dst_formatted and re.search(r"%[0-9]+\$", localized))):
            return None
    if source[0] != target[0] or source[1] != target[1] or source[2] or target[2]:
        return (f"expected arguments {dict(source[0])}, literals {dict(source[1])}; "
                f"found {dict(target[0])}, literals {dict(target[1])}; "
                f"unparsed percent offsets default={source[2]} zh={target[2]}")
    return None


def audit(default_files, chinese_files):
    default, issues = parse_resources(default_files)
    zh, zh_errors = parse_resources(chinese_files)
    issues.extend(zh_errors)

    def issue(kind, key, detail, a=None, b=None, always=False):
        fingerprint = tuple(r.signature() if r else None for r in (a, b))
        issues.append(Issue(kind, key, detail, fingerprint, always))

    def plural_items(resource):
        items = {}
        for item in resource.element.findall("item"):
            q = item.get("quantity")
            if q not in QUANTITIES or q in items:
                issue("plural", resource.key, f"{resource.path}: invalid/duplicate quantity {q}",
                      resource, always=True)
                continue
            items[q] = item
        if "other" not in items:
            issue("plural", resource.key, f"{resource.path}: missing 'other' quantity",
                  resource, always=True)
        return items

    for key, source in sorted(default.items()):
        if source.element.get("translatable") == "false":
            continue
        loc = zh.get(key)
        src_parts = plural_items(source) if key[0] == "plurals" else None
        if loc is None:
            issue("missing", key, f"{source.path}: missing in values-zh", source)
            continue
        if key[0] == "plurals":
            dst_parts = plural_items(loc)
            # Chinese requires only other; if additional categories exist, compare
            # with matching default category or default other fallback.
            pairs = [(q, src_parts.get(q, src_parts.get("other")), dst)
                     for q, dst in dst_parts.items()]
        elif key[0] == "array":
            src_parts = list(source.element.findall("item"))
            dst_parts = list(loc.element.findall("item"))
            if len(src_parts) != len(dst_parts):
                issue("array", key, f"{loc.path}: array length {len(dst_parts)}, expected {len(src_parts)}",
                      source, loc)
            pairs = [(str(i), a, b) for i, (a, b) in enumerate(zip(src_parts, dst_parts))]
        else:
            pairs = [("value", source.element, loc.element)]
        for part, a, b in pairs:
            if a is None:
                continue
            if body(a).strip() and not body(b).strip():
                issue("empty", (*key, part), f"{loc.path}: empty translation", source, loc)
            mismatch = compare_format(body(a), body(b),
                                      formatted(source.element) and formatted(a),
                                      formatted(loc.element) and formatted(b))
            if mismatch:
                issue("format", (*key, part), f"{loc.path}: {mismatch}", source, loc)

    for key, loc in sorted(zh.items()):
        if key not in default:
            issue("orphan", key, f"{loc.path}: no default resource", None, loc)
    return issues


def current_files(root, locale):
    return [(p.relative_to(root).as_posix(), p.read_bytes())
            for p in sorted((root / RES_PATH / locale).glob("*.xml"))]


def git(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args], stderr=subprocess.PIPE)


def git_files(root, commit, locale):
    directory = (RES_PATH / locale).as_posix()
    names = git(root, "ls-tree", "-rz", "--name-only", commit, "--", directory).decode().split("\0")
    return [(name, git(root, "show", f"{commit}:{name}")) for name in names
            if name.endswith(".xml") and Path(name).parent.as_posix() == directory]


def classify(current, baseline):
    old = {(issue.kind, issue.key, issue.fingerprint) for issue in baseline}
    return [(issue, "warning" if not issue.always_error and
             (issue.kind, issue.key, issue.fingerprint) in old else "error")
            for issue in current]


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path,
                        default=Path(__file__).resolve().parents[2], help="repository root")
    parser.add_argument("--base", help="existing Git ref used to warn on unchanged legacy issues")
    args = parser.parse_args(argv)
    root = args.root.resolve()
    try:
        files = [current_files(root, locale) for locale in LOCALES]
        if not all(files):
            raise ValueError("default or Chinese resource directory has no XML files")
        current = audit(*files)
        baseline = []
        if args.base:
            commit = git(root, "rev-parse", "--verify", "--end-of-options", args.base + "^{commit}").decode().strip()
            base_files = [git_files(root, commit, locale) for locale in LOCALES]
            if not all(base_files):
                raise ValueError("baseline lacks default or Chinese XML files")
            baseline = audit(*base_files)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 2
    counts = Counter()
    for issue, level in classify(current, baseline):
        counts[level] += 1
        print(f"{level}: {issue.kind} {'/'.join(issue.key)}: {issue.detail}")
    print(f"Chinese resource audit: {counts['error']} errors, {counts['warning']} unchanged legacy warnings")
    return int(counts["error"] != 0)


if __name__ == "__main__":
    sys.exit(main())
