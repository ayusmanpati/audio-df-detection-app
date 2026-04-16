from pathlib import Path
import tempfile
from fastapi import FastAPI, UploadFile, File, HTTPException
import joblib
import time
import numpy as np

from feature_extraction import extract_full_praat_metrics, MODEL_FEATURE_ORDER

app = FastAPI()
FAKE_THRESHOLD = 0.60

# Load model
MODEL_PATH = Path(__file__).resolve().parent / "rf_model.pkl"
if not MODEL_PATH.exists():
    raise FileNotFoundError(f"Model file not found at: {MODEL_PATH}")
model = joblib.load(MODEL_PATH)

FEATURE_LABELS = {
    "Max_Pitch_Hz": "max pitch",
    "Min_Pitch_Hz": "min pitch",
    "Num_Pulses": "number of pulses",
    "Shimmer_Local_dB": "shimmer (dB)",
    "HNR_Mean": "harmonics-to-noise ratio",
    "Jitter_Abs": "jitter (absolute)",
    "Median_Pitch_Hz": "median pitch",
    "Mean_Pitch_Hz": "mean pitch",
    "NHR_Mean": "noise-to-harmonics ratio",
}


def _build_reason(metrics: dict, fake_probability: float, prediction: int) -> str:
    confidence = fake_probability if prediction == 1 else (1.0 - fake_probability)
    importances = getattr(model, "feature_importances_", None)

    if importances is None or len(importances) != len(MODEL_FEATURE_ORDER):
        label = "Fake" if prediction == 1 else "Real"
        return f"Predicted {label} with {confidence * 100:.1f}% confidence based on extracted voice features."

    ranked_idx = np.argsort(importances)[::-1][:3]
    signal_parts = []

    for idx in ranked_idx:
        key = MODEL_FEATURE_ORDER[int(idx)]
        value = metrics.get(key, 0.0)
        label = FEATURE_LABELS.get(key, key)
        signal_parts.append(f"{label}={value:.4f}")

    verdict = "Fake" if prediction == 1 else "Real"
    joined = ", ".join(signal_parts)
    return (
        f"Predicted {verdict} with {confidence * 100:.1f}% confidence. "
        f"Most influential signals: {joined}."
    )

def _validate_audio_upload(file: UploadFile) -> None:
    if file.content_type and not file.content_type.startswith("audio/"):
        raise HTTPException(status_code=400, detail="Only audio files are supported")

# API
@app.post("/predict")
async def predict(file: UploadFile = File(...)):
    _validate_audio_upload(file)

    suffix = Path(file.filename or "audio.wav").suffix or ".wav"
    temp_path = None

    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as tmp:
            temp_path = tmp.name
            tmp.write(await file.read())

        start = time.perf_counter()
        metrics = extract_full_praat_metrics(temp_path)
        features = np.array([[metrics[name] for name in MODEL_FEATURE_ORDER]], dtype=np.float64)
        # Use a tuned probability threshold to reduce real->fake false positives.
        fake_probability = float(model.predict_proba(features)[0][1])
        prediction = 1 if fake_probability >= FAKE_THRESHOLD else 0
        elapsed = time.perf_counter() - start
        reason = _build_reason(metrics, fake_probability, prediction)

        return {
            "result": "Fake" if prediction == 1 else "Real",
            "time_taken": f"{elapsed:.3f}",
            "confidence": f"{(fake_probability if prediction == 1 else 1.0 - fake_probability):.3f}",
            "reason": reason,
        }
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"Audio processing failed: {exc}")
    finally:
        if temp_path:
            try:
                Path(temp_path).unlink(missing_ok=True)
            except OSError:
                pass


@app.post("/extract-features")
async def extract_features(file: UploadFile = File(...)):
    _validate_audio_upload(file)

    suffix = Path(file.filename or "audio.wav").suffix or ".wav"
    temp_path = None

    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as tmp:
            temp_path = tmp.name
            tmp.write(await file.read())

        start = time.perf_counter()
        metrics = extract_full_praat_metrics(temp_path)
        elapsed = time.perf_counter() - start

        return {
            "features": metrics,
            "time_taken": f"{elapsed:.3f}",
        }
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"Audio processing failed: {exc}")
    finally:
        if temp_path:
            try:
                Path(temp_path).unlink(missing_ok=True)
            except OSError:
                pass