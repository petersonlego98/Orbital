import tempfile
import unittest
from pathlib import Path

from funnel_reports import DAY, load_manifest, read_report
from review_retention import render, summarize


class RetentionReviewTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.report = self.root / "local-funnel.properties"
        self.report.write_text("# Orbital\nstartUtcDay=0\nD0=20\ncohort=new\nD30=2592000001\n")

    def test_requires_full_utc_day_even_if_already_returned(self):
        samples = [read_report(self.report, 31 * DAY - 1), read_report(self.report, 31 * DAY)]
        groups, incomplete, unknown = summarize(samples, 30)
        self.assertEqual((groups["new"], incomplete, unknown), ([1, 1], 1, 0))

    def test_exact_day_does_not_fill_gaps_or_mix_groups(self):
        first = read_report(self.report, 31 * DAY)
        self.report.write_text("startUtcDay = 0\nD0 = 20\ncohort = existing\nD7 = 604800000\n")
        samples = [first, read_report(self.report, 8 * DAY)]
        groups, _, _ = summarize(samples, 7)
        self.assertEqual(groups["new"], [0, 1])
        self.assertEqual(groups["existing"], [1, 1])
        self.assertIn("| D7 | restored | 0 | 0 | — |", render(samples))

    def test_restoration_does_not_reclassify_past_returns(self):
        self.report.write_text("startUtcDay=0\nD0=10\ncohort=restored\nrestored.restored=172800000\nD1=86400000\n")
        samples = [read_report(self.report, 8 * DAY)]
        self.assertEqual(summarize(samples, 1)[2], 1)
        self.assertEqual(summarize(samples, 7)[0]["restored"], [0, 1])

    def test_manifest_relative_paths_timezones_and_duplicates(self):
        manifest = self.root / "samples.csv"
        header = "sample,report,observed_until\n"
        row = "a,local-funnel.properties,1970-01-31T21:00:00-03:00\n"
        manifest.write_text(header + row)
        self.assertIn("| D30 | new | 1 | 1 | 100,0% |", render(load_manifest(manifest)))
        manifest.write_text(header + row * 2)
        with self.assertRaisesRegex(ValueError, "linha 3"):
            load_manifest(manifest)

    def test_milestone_cutoff_and_legacy_reports(self):
        old = read_report(self.report, 31 * DAY)
        with self.report.open("a") as out:
            out.write("reviewStart=20\nnew.delivered=21\nnew.routeRepeated=86400000\n"
                      "new.contractAccepted=30\nnew.contractCompleted=40\nnew.contractClaimed=41\n"
                      "new.founderPreview=50\nnew.founderInterest=51\n")
        text = render([old, read_report(self.report, 31 * DAY)])
        self.assertIn("| D0 | new | 1 | 0 | 0 | 1 | 0 | 1 | 1 | 1 | 1 | 1 |", text)
        self.assertIn("| D1 | new | 1 | 0 | 0 | 1 | 1 | 1 | 1 | 1 | 1 | 1 |", text)
        self.assertIn("desde D0: 1", text)

    def test_restored_milestones_use_current_group_only(self):
        self.report.write_text("startUtcDay=0\nD0=10\nreviewStart=10\ncohort=restored\n"
                               "new.sent=11\nrestored.restored=12\nrestored.delivered=13\n")
        text = render([read_report(self.report, DAY)])
        self.assertIn("| D0 | restored | 1 | 0 | 0 | 1 |", text)

    def test_no_partial_rates_and_correct_eligible_denominator(self):
        self.report.write_text("startUtcDay=0\nD0=20\nreviewStart=20\ncohort=new\nnew.automation=21\n")
        partial = read_report(self.report, DAY - 1)
        self.assertIn("Nenhuma instalação", render([partial]))
        full = read_report(self.report, DAY)
        self.report.write_text("startUtcDay=0\nD0=20\nreviewStart=20\ncohort=new\n")
        text = render([partial, full, read_report(self.report, DAY)], "2.0", "teste")
        self.assertIn("| D0 | new | 0,0% | 50,0% | 0,0% |", text)
        self.assertIn("Versão 2.0. Origem teste.", text)

    def test_diagnostics_count_installation_once_even_across_restore(self):
        self.report.write_text("startUtcDay=0\nD0=10\nreviewStart=10\ncohort=restored\n"
                               "new.sent=11\nrestored.restored=12\nrestored.sent=13\n")
        text = render([read_report(self.report, 14)])
        self.assertIn("Envio: 1", text)
        self.assertNotIn("%", text)

    def test_reject_inconsistent_dates(self):
        with self.assertRaises(ValueError):
            read_report(self.report, 8 * DAY)
        self.report.write_text("startUtcDay=0\nD0=20\ncohort=new\nD1=30\n")
        with self.assertRaises(ValueError):
            read_report(self.report, 2 * DAY)
