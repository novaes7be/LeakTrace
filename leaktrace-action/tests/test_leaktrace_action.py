"""Testes do script da Action: python3 -m unittest discover -s leaktrace-action/tests"""

import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import leaktrace_action as action  # noqa: E402


def result(data_type, severity, uri="io/x/demo/Controller.java", line=22, occurrences=1, sink="LOG"):
    location = {"logicalLocations": [{"fullyQualifiedName": "io.x.demo.Controller#register"}]}
    if uri:
        location["physicalLocation"] = {"artifactLocation": {"uri": uri}, "region": {"startLine": line}}
    return {
        "ruleId": data_type, "level": "error", "message": {"text": data_type + " ([MASCARADO])"},
        "locations": [location],
        "codeFlows": [{"threadFlows": [{"locations": [{"location": json.loads(json.dumps(location))}]}]}],
        "properties": {"occurrences": occurrences, "severity": severity, "dataType": data_type, "sinkType": sink},
    }


def sarif(*found, dropped=0):
    return {"version": "2.1.0", "runs": [{"tool": {"driver": {"name": "LeakTrace"}}, "results": list(found),
                                           "properties": {"dropped": dropped}}]}


class RepoTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = self.tmp.name
        for path in ["demo/src/main/java/io/x/demo/Controller.java", "demo/src/test/java/io/x/demo/Controller.java",
                     "lib/src/main/java/io/x/A.java", "other/src/main/java/io/x/A.java",
                     "demo/target/classes/io/x/demo/Gen.java", "README.md"]:
            full = os.path.join(self.root, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            open(full, "w").close()

    def tearDown(self):
        self.tmp.cleanup()

    def test_index_skips_build_dirs(self):
        sources = action.index_sources(self.root)
        self.assertIn("demo/src/main/java/io/x/demo/Controller.java", sources)
        self.assertFalse(any("target" in s for s in sources))
        self.assertFalse(any(s.endswith(".md") for s in sources))

    def test_resolve_prefers_main_and_rejects_ambiguity(self):
        sources = action.index_sources(self.root)
        self.assertEqual("demo/src/main/java/io/x/demo/Controller.java",
                         action.resolve("io/x/demo/Controller.java", sources))
        self.assertIsNone(action.resolve("io/x/A.java", sources))
        self.assertIsNone(action.resolve("io/x/Nada.java", sources))
        self.assertIsNone(action.resolve("x/demo/Controller.jav", sources))

    def test_main_maps_all_locations_and_writes_outputs(self):
        source = os.path.join(self.root, "in.sarif")
        with open(source, "w") as out:
            json.dump(sarif(result("CPF", "HIGH"), result("TOKEN", "CRITICAL", uri="io/x/Nada.java")), out)
        out_file, summary_file = os.path.join(self.root, "out.sarif"), os.path.join(self.root, "s.md")
        outputs = os.path.join(self.root, "outputs")
        os.environ["GITHUB_OUTPUT"] = outputs
        try:
            code = action.main(["--sarif", source, "--out", out_file, "--summary", summary_file,
                                "--root", self.root, "--fail-on", "high"])
        finally:
            del os.environ["GITHUB_OUTPUT"]
        self.assertEqual(0, code)
        mapped = json.load(open(out_file))
        first = mapped["runs"][0]["results"][0]
        expected = "demo/src/main/java/io/x/demo/Controller.java"
        self.assertEqual(expected, first["locations"][0]["physicalLocation"]["artifactLocation"]["uri"])
        flow = first["codeFlows"][0]["threadFlows"][0]["locations"][0]["location"]
        self.assertEqual(expected, flow["physicalLocation"]["artifactLocation"]["uri"])
        self.assertEqual("io/x/Nada.java", mapped["runs"][0]["results"][1]["locations"][0]["physicalLocation"]
                         ["artifactLocation"]["uri"])
        self.assertEqual("results=2\nexceeds=true\n", open(outputs).read())
        self.assertIn("Limite para falhar: `HIGH`", open(summary_file).read())

    def test_library_call_site_falls_back_to_origin_in_repo(self):
        found = result("TOKEN", "CRITICAL", uri="tools/jackson/Ser.java")
        found["locations"][0]["logicalLocations"][0]["fullyQualifiedName"] = "tools.jackson.Ser#serialize"
        origin = {"physicalLocation": {"artifactLocation": {"uri": "io/x/demo/Controller.java"}},
                  "logicalLocations": [{"fullyQualifiedName": "io.x.demo.Controller#token"}],
                  "message": {"text": "origem"}}
        found["codeFlows"][0]["threadFlows"][0]["locations"].insert(0, {"location": origin})
        in_repo = result("CPF", "HIGH")
        nowhere = result("X", "LOW", uri="lib/Nada.java")
        report = sarif(found, in_repo, nowhere)
        sources = action.index_sources(self.root)
        action.map_locations(report, sources, {})

        self.assertEqual(1, action.relocate(report, sources))
        moved = report["runs"][0]["results"][0]
        self.assertEqual("demo/src/main/java/io/x/demo/Controller.java",
                         moved["locations"][0]["physicalLocation"]["artifactLocation"]["uri"])
        self.assertNotIn("message", moved["locations"][0])
        self.assertEqual({"startLine": 1}, moved["locations"][0]["physicalLocation"]["region"])
        self.assertNotIn("region", origin["physicalLocation"], "o passo do fluxo não muda")
        self.assertEqual("tools.jackson.Ser#serialize", moved["properties"]["callSite"])
        self.assertIn("(origem; escrito em `tools.jackson.Ser#serialize`)", action.summary(report))
        self.assertEqual("lib/Nada.java",
                         report["runs"][0]["results"][2]["locations"][0]["physicalLocation"]["artifactLocation"]["uri"])

    def test_main_rejects_missing_file_and_bad_threshold(self):
        args = ["--out", "x", "--summary", "y", "--root", self.root]
        self.assertEqual(2, action.main(["--sarif", os.path.join(self.root, "nada.sarif")] + args))
        with self.assertRaises(SystemExit):
            action.main(["--sarif", "x", "--fail-on", "ALTO"] + args)


class SummaryTest(unittest.TestCase):

    def test_table_sorted_by_severity_without_values(self):
        text = action.summary(sarif(result("EMAIL", "LOW"), result("PASSWORD", "CRITICAL", occurrences=3),
                                    result("CPF", "HIGH", uri=None, sink="HTTP_RESPONSE"), dropped=4))
        self.assertTrue(text.startswith(action.MARKER))
        self.assertIn("3 vazamento(s) distinto(s), 5 ocorrência(s)", text)
        rows = [line for line in text.splitlines() if line.startswith("| ") and "Severidade" not in line]
        self.assertEqual(["CRITICAL", "HIGH", "LOW"], [row.split("|")[1].strip() for row in rows])
        self.assertIn("`io/x/demo/Controller.java:22`", rows[0])
        self.assertIn("`io.x.demo.Controller#register`", rows[1])
        self.assertIn("4 evento(s) descartados", text)
        self.assertNotIn("MASCARADO", text)

    def test_empty_and_truncated(self):
        self.assertIn("Nenhum dado sensível", action.summary(sarif()))
        many = action.summary(sarif(*[result("CPF", "HIGH", line=i) for i in range(action.MAX_ROWS + 2)]))
        self.assertIn("Mais 2 vazamento(s)", many)

    def test_cells_are_escaped(self):
        text = action.summary(sarif(result("A|B", "LOW")))
        self.assertIn("A\\|B", text)

    def test_exceeds(self):
        report = sarif(result("CPF", "HIGH"), result("X", "WEIRD"))
        self.assertFalse(action.exceeds(report, "NONE"))
        self.assertFalse(action.exceeds(report, ""))
        self.assertFalse(action.exceeds(report, "CRITICAL"))
        self.assertTrue(action.exceeds(report, "HIGH"))
        self.assertTrue(action.exceeds(report, "low"))


if __name__ == "__main__":
    unittest.main()
