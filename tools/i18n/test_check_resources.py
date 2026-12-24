import unittest

from check_resources import audit, classify, compare_format


def xml(*entries):
    return "<resources>" + "".join(entries) + "</resources>"


def string(name, body, attrs=""):
    return f'<string name="{name}" {attrs}>{body}</string>'


def files(locale, *entries):
    return [(f"android/app/src/main/res/{locale}/strings.xml", xml(*entries))]


def check(default, localized):
    return audit(files("values", *default), files("values-zh", *localized))


class FormatTest(unittest.TestCase):
    def test_position_reordering_is_valid(self):
        self.assertIsNone(compare_format("%1$s %2$d", "%2$d 个 %1$s"))

    def test_argument_missing_added_and_wrong_type(self):
        for default, loc in [("%1$s %2$d", "%1$s"), ("%1$s", "%1$s %2$d"),
                             ("%1$s", "%1$d"), ("%1$s", "%1$s %1$s")]:
            with self.subTest(default=default, loc=loc):
                self.assertIsNotNone(compare_format(default, loc))

    def test_implicit_and_reused_index(self):
        self.assertIsNone(compare_format("%s %d %<d", "%2$d %2$d 个 %1$s"))
        self.assertIsNotNone(compare_format("%s %d", "%d %s"))

    def test_plain_percent_and_escaped_percent(self):
        self.assertIsNone(compare_format("100% local-first", "100% 本地优先"))
        self.assertIsNone(compare_format("100% free", "100% 免费"))
        self.assertIsNone(compare_format("%1$d%% free", "剩余 %1$d%%"))
        self.assertIsNotNone(compare_format("%1$d%% free", "剩余 %1$d%"))

    def test_formatted_false(self):
        self.assertIsNone(compare_format("example %s", "示例 %d", False, False))
        self.assertIsNotNone(compare_format("%1$d", "%1$d", True, False))

    def test_date_formats_and_invalid_argument(self):
        self.assertIsNone(compare_format("%1$tY", "%1$tY 年"))
        self.assertIsNotNone(compare_format("%1$tY", "%1$ty"))
        self.assertIsNotNone(compare_format("%1$q", "文字"))

    def test_line_breaks_not_mandatory(self):
        self.assertIsNone(compare_format(r"Hello\n%1$s", "您好：%1$s"))

    def test_xml_entities(self):
        self.assertEqual(check([string("name", "A &amp; B: %1$s")],
                               [string("name", "甲 &amp; 乙：%1$s")]), [])


class ResourceTest(unittest.TestCase):
    def test_missing_excludes_nontranslatable(self):
        issues = check([string("brand", "Name", 'translatable="false"'),
                        string("action", "Open")], [])
        self.assertEqual([(i.kind, i.key) for i in issues], [("missing", ("string", "action"))])

    def test_duplicate_across_files_and_malformed_xml(self):
        default = files("values", string("name", "A"))
        default.append(("values/more.xml", xml(string("name", "B"))))
        zh = [("values-zh/strings.xml", "<resources>")]
        issues = audit(default, zh)
        self.assertIn("duplicate", [i.kind for i in issues])
        self.assertIn("xml", [i.kind for i in issues])
        errors = classify(issues, issues)
        self.assertEqual([level for i, level in errors if i.kind in {"xml", "duplicate"}],
                         ["error", "error"])

    def test_chinese_other_plural_uses_default_other(self):
        default = ['<plurals name="files"><item quantity="one">1 file</item>'
                   '<item quantity="other">%1$d files</item></plurals>']
        loc = ['<plurals name="files"><item quantity="other">%1$d 个文件</item></plurals>']
        self.assertEqual(check(default, loc), [])

    def test_plural_contract_and_missing_other(self):
        default = ['<plurals name="files"><item quantity="other">%1$d files</item></plurals>']
        wrong = ['<plurals name="files"><item quantity="other">%1$s 个文件</item></plurals>']
        missing = ['<plurals name="files"><item quantity="one">一个文件</item></plurals>']
        self.assertEqual([i.kind for i in check(default, wrong)], ["format"])
        self.assertIn("plural", [i.kind for i in check(default, missing)])

    def test_array_length_and_argument(self):
        default = ['<string-array name="items"><item>%1$s</item><item>X</item></string-array>']
        loc = ['<string-array name="items"><item>%1$d</item></string-array>']
        self.assertEqual([i.kind for i in check(default, loc)], ["array", "format"])

    def test_orphan_and_empty(self):
        self.assertEqual([i.kind for i in check([string("known", "A")],
                          [string("known", ""), string("unknown", "B")])], ["empty", "orphan"])

    def test_baseline_allows_only_unchanged_issue(self):
        old = check([string("name", "%1$s")], [string("name", "缺失")])
        self.assertEqual(classify(old, old)[0][1], "warning")
        changed = check([string("name", "%1$s")], [string("name", "仍然缺失")])
        self.assertEqual(classify(changed, old)[0][1], "error")
        fixed = check([string("name", "%1$s")], [string("name", "%1$s")])
        self.assertEqual(classify(fixed, old), [])

    def test_new_or_changed_missing_key_fails(self):
        old = check([string("existing", "Old")], [])
        new = check([string("existing", "Updated"), string("new", "New")], [])
        self.assertEqual([level for _, level in classify(new, old)], ["error", "error"])


if __name__ == "__main__":
    unittest.main()
