from pathlib import Path

import numpy as np
import parselmouth
from parselmouth.praat import call


# This order must stay aligned with training and inference code.
MODEL_FEATURE_ORDER = [
    "Max_Pitch_Hz",
    "Min_Pitch_Hz",
    "Num_Pulses",
    "Shimmer_Local_dB",
    "HNR_Mean",
    "Jitter_Abs",
    "Median_Pitch_Hz",
    "Mean_Pitch_Hz",
    "NHR_Mean",
]


def _safe_value(report: str, query: str) -> float:
    for line in report.split("\n"):
        if query in line:
            try:
                return float(line.split(":")[-1].strip().split()[0])
            except (ValueError, IndexError):
                return 0.0
    return 0.0


def extract_full_praat_metrics(file_path: str) -> dict:
    sound = parselmouth.Sound(file_path)
    pitch = sound.to_pitch()
    pulses = call([sound, pitch], "To PointProcess (cc)")

    report = call(
        [sound, pitch, pulses],
        "Voice report...",
        0,
        0,
        75,
        500,
        1.3,
        1.6,
        0.03,
        0.45,
    )

    locally_unvoiced = _safe_value(report, "Fraction of locally unvoiced frames")
    voicing_fraction = 1.0 - locally_unvoiced if locally_unvoiced else 0.0

    return {
        "file": Path(file_path).name,
        "Mean_Pitch_Hz": _safe_value(report, "Mean pitch"),
        "Median_Pitch_Hz": _safe_value(report, "Median pitch"),
        "Min_Pitch_Hz": _safe_value(report, "Minimum pitch"),
        "Max_Pitch_Hz": _safe_value(report, "Maximum pitch"),
        "Num_Pulses": _safe_value(report, "Number of pulses"),
        "Num_Periods": _safe_value(report, "Number of periods"),
        "Voicing_Fraction": voicing_fraction,
        "Jitter_Local": _safe_value(report, "Jitter (local)"),
        "Jitter_Abs": _safe_value(report, "Jitter (local, absolute)"),
        "Jitter_RAP": _safe_value(report, "Jitter (rap)"),
        "Jitter_PPQ5": _safe_value(report, "Jitter (ppq5)"),
        "Jitter_DDP": _safe_value(report, "Jitter (ddp)"),
        "Shimmer_Local": _safe_value(report, "Shimmer (local)"),
        "Shimmer_Local_dB": _safe_value(report, "Shimmer (local, dB)"),
        "Shimmer_APQ3": _safe_value(report, "Shimmer (apq3)"),
        "Shimmer_APQ5": _safe_value(report, "Shimmer (apq5)"),
        "Shimmer_APQ11": _safe_value(report, "Shimmer (apq11)"),
        "Shimmer_DDA": _safe_value(report, "Shimmer (dda)"),
        "HNR_Mean": _safe_value(report, "Mean harmonics-to-noise ratio"),
        "NHR_Mean": _safe_value(report, "Mean noise-to-harmonics ratio"),
    }


def extract_model_features(file_path: str) -> np.ndarray:
    metrics = extract_full_praat_metrics(file_path)
    vector = [metrics[name] for name in MODEL_FEATURE_ORDER]
    return np.array(vector, dtype=np.float64).reshape(1, -1)
