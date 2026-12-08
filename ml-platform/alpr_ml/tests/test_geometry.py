import cv2
import numpy as np
import pytest

from alpr_ml.geometry import (
    expand_bounding_box,
    fit_quad_to_mask,
    mask_quad_iou,
    parse_yolo_pose_label,
    sort_corners_clockwise,
    validate_quad,
    yolo_pose_label,
)
from alpr_ml.preprocess import expand_quad

CANONICAL = np.array([[100, 150], [280, 155], [275, 210], [95, 205]], dtype=np.float32)


@pytest.mark.parametrize("perm", [[0, 1, 2, 3], [2, 0, 3, 1], [3, 2, 1, 0], [1, 3, 0, 2]])
def test_sort_restores_clockwise_order(perm):
    np.testing.assert_allclose(sort_corners_clockwise(CANONICAL[perm]), CANONICAL, atol=1e-4)


def test_sort_handles_strongly_skewed_quads():
    # Found by random search: the previous argmin(x+y)/argmin(y-x) rule returned a
    # self-intersecting order for this quad (and for ~15k of 20k random simple quads).
    quad = np.array([[23.2, 50.7], [54.9, 8.4], [72.8, 12.4], [38.5, 86.5]])
    for perm in ([0, 1, 2, 3], [3, 1, 0, 2], [2, 3, 1, 0]):
        assert validate_quad(sort_corners_clockwise(quad[perm]), normalized=False)[0]


def test_sort_handles_rotation():
    w, h, a = 120.0, 40.0, np.deg2rad(50)
    rot = np.array([[np.cos(a), -np.sin(a)], [np.sin(a), np.cos(a)]])
    quad = (np.array([[-w, -h], [w, -h], [w, h], [-w, h]]) / 2) @ rot.T + 200
    assert validate_quad(sort_corners_clockwise(quad[[2, 0, 3, 1]]), normalized=False)[0]


def test_validate_quad_rejects_bad_shapes():
    norm = CANONICAL / 400.0
    assert validate_quad(norm) == (True, "ok")
    assert "counter-clockwise" in validate_quad(norm[[0, 3, 2, 1]])[1]
    assert "self-intersecting" in validate_quad(norm[[0, 2, 1, 3]])[1]
    oob = norm.copy()
    oob[1, 0] = 1.05
    assert "outside" in validate_quad(oob)[1]


def test_expand_bounding_box():
    assert expand_bounding_box((100.0, 150.0, 200.0, 200.0), 400, 400, 0.15) == (85, 142, 215, 207)


def test_fit_quad_to_mask_recovers_polygon():
    mask = np.zeros((384, 384), dtype=np.uint8)
    gt = np.array([[80, 160], [300, 168], [296, 216], [78, 208]], dtype=np.int32)
    cv2.fillPoly(mask, [gt], 255)
    quad = fit_quad_to_mask(mask)
    assert quad is not None
    assert mask_quad_iou(mask, quad) >= 0.95
    np.testing.assert_allclose(quad, gt, atol=2.0)


def test_yolo_pose_label_round_trip():
    line = yolo_pose_label(CANONICAL, 400, 300)
    tokens = line.split()
    assert len(tokens) == 17 and tokens[0] == "0"
    np.testing.assert_allclose(parse_yolo_pose_label(line), CANONICAL / [400, 300], atol=1e-6)


def test_expand_quad_grows_along_plate_edges():
    rect = np.array([[100.0, 50.0], [300.0, 50.0], [300.0, 100.0], [100.0, 100.0]], dtype=np.float32)
    np.testing.assert_allclose(expand_quad(rect, 0.0, 0.0), rect, atol=1e-6)

    grown = expand_quad(rect, width_expansion=0.08, height_expansion=0.02)
    expected = np.array([[92.0, 49.5], [308.0, 49.5], [308.0, 100.5], [92.0, 100.5]], dtype=np.float32)
    np.testing.assert_allclose(grown, expected, atol=1e-5)

    # Skewed/rotated quad stays simple and clockwise after expansion
    skewed_grown = expand_quad(CANONICAL, width_expansion=0.16, height_expansion=0.04)
    assert validate_quad(skewed_grown, normalized=False) == (True, "ok")
    assert np.linalg.norm(skewed_grown[1] - skewed_grown[0]) == pytest.approx(
        np.linalg.norm(CANONICAL[1] - CANONICAL[0]) * 1.16, rel=1e-3
    )
