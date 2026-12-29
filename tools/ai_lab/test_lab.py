"""No weights, network or Docker required for the pure functions."""
import unittest

from benchmark import fold, metrics, rrf
from explain import accepted


class LabTest(unittest.TestCase):
    def test_metrics_use_full_relevant_set(self):
        result = metrics(["x", "b"], {"a", "b"})
        self.assertEqual(result["recall"], 0.5)
        self.assertEqual(result["precision"], 0.1)
        self.assertEqual(result["mrr"], 0.5)
        self.assertAlmostEqual(result["ndcg"], 0.3868528072)
        self.assertEqual(metrics([], {"a"})["ndcg"], 0)
        self.assertEqual(metrics(["b","a"], {"a","b"})["ndcg"], 1)

    def test_duplicate_hits_cannot_inflate_recall(self):
        with self.assertRaises(ValueError):
            metrics(["a","a"], {"a"})

    def test_rrf_combines_independent_rankings_and_breaks_ties(self):
        self.assertEqual(rrf(["c","b"], ["a","b"]), ["b","a","c"])
        self.assertEqual(rrf(["z","a"], []), ["z","a"])
        self.assertEqual(rrf([], []), [])

    def test_vietnamese_normalization(self):
        self.assertEqual(fold("Điều phối dữ liệu"), "dieu phoi du lieu")

    def test_explanation_shape_is_not_a_semantic_verdict(self):
        item = {"id": "J4", "source": "cv2-s04"}
        valid = {"id": "J4", "sources": ["cv2-s04"], "explanation": "Một câu."}
        self.assertTrue(accepted(valid, item))
        for invalid in (None, [], {**valid, "id": "J5"}, {**valid, "sources": ["cv3-s04"]},
                        {**valid, "decision": "pass"}, {**valid, "explanation": ""}):
            self.assertFalse(accepted(invalid, item))
        self.assertTrue(accepted({**valid, "id": "J6", "sources": []}, {"id":"J6","source":None}))


if __name__ == "__main__":
    unittest.main()
