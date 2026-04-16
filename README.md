# Deepfake Audio Detection (VoxShield)

A full-stack mobile + backend system that classifies voice clips as **Real** or **Fake** (deepfake/synthetic), then returns:

- Verdict
- Inference latency
- Confidence score
- Human-readable reason based on influential acoustic signals

This repository contains:

- An Android app (Java) for recording/uploading audio under `mobile/`
- A FastAPI backend for inference and feature extraction
- A training pipeline to retrain the RandomForest model from your dataset

## 1. Problem and Goal

AI-generated voice is becoming harder to distinguish from real human speech. This project provides a practical, lightweight mobile workflow for deepfake voice screening:

1. User records or uploads audio from the app
2. Backend extracts acoustic features using Praat/Parselmouth
3. ML model predicts Real/Fake
4. App displays verdict + confidence + explanation

## 2. Key Features

- Upload audio from device storage
- Record audio in-app and auto-convert PCM to WAV
- FastAPI inference endpoint with upload validation and safe temp-file handling
- Tuned decision threshold on model probability to reduce false positives
- Explainability string built from top influential features
- Dedicated feature extraction endpoint for analysis workflows
- Retraining script for dataset updates
- Deployment-ready backend with requirements and Procfile

## 3. High-Level Architecture

```text
Android App (Java, Retrofit)
        |
        v
FastAPI Backend (Python)
        |
        +--> Parselmouth/Praat feature extraction
        |
        +--> RandomForest model (joblib)
        |
        v
JSON response: result + confidence + reason + latency
```

## 4. Repository Structure

```text
.
|-- mobile/
|   |-- app/
|   |   |-- src/main/java/com/ayusman/deepfakeaudio/
|   |   |   |-- MainActivity.java
|   |   |   |-- api/
|   |   |   |   |-- ApiClient.java
|   |   |   |   `-- ApiService.java
|   |   |   `-- model/
|   |   |       `-- PredictionResponse.java
|   |   `-- src/main/res/
|   |       |-- layout/activity_main.xml
|   |       |-- values/strings.xml
|   |       |-- values/colors.xml
|   |       `-- drawable/*
|   |-- build.gradle
|   |-- settings.gradle
|   |-- gradlew
|   `-- gradle/
|-- backend/
|   |-- api_server.py
|   |-- feature_extraction.py
|   |-- train_model.py
|   |-- rf_model.pkl
|   |-- requirements.txt
|   `-- Procfile
`-- README.md
```

## 5. Tech Stack

### Mobile

- Android (Java)
- ViewBinding
- Retrofit + OkHttp + Gson
- Material Components

### Backend / ML

- Python + FastAPI
- Uvicorn
- scikit-learn (RandomForestClassifier)
- joblib
- numpy
- praat-parselmouth
- python-multipart

## 6. Detection Pipeline (Current Logic)

### 6.1 Backend inference flow

1. Validate file is audio MIME type
2. Save upload to temp file
3. Extract acoustic metrics from Praat voice report
4. Build 9-feature vector in fixed order
5. Run model probability
6. Apply threshold: fake if probability >= 0.60
7. Build explanation from top model feature importances
8. Return JSON response
9. Delete temp file in finally block

### 6.2 Model feature order used for inference and training

1. Max_Pitch_Hz
2. Min_Pitch_Hz
3. Num_Pulses
4. Shimmer_Local_dB
5. HNR_Mean
6. Jitter_Abs
7. Median_Pitch_Hz
8. Mean_Pitch_Hz
9. NHR_Mean

## 7. API Reference

Base URL is environment-specific (local LAN, emulator, or deployed URL).

### POST /predict

- Content-Type: multipart/form-data
- Field name: file
- Response:

```json
{
	"result": "Real",
	"time_taken": "0.432",
	"confidence": "0.913",
	"reason": "Predicted Real with 91.3% confidence. Most influential signals: ..."
}
```

### POST /extract-features

- Content-Type: multipart/form-data
- Field name: file
- Response:

```json
{
	"features": {
		"file": "sample.wav",
		"Mean_Pitch_Hz": 201.2,
		"Median_Pitch_Hz": 198.5
	},
	"time_taken": "0.476"
}
```

### Interactive docs

When backend is running locally, open:

- http://127.0.0.1:8000/docs

## 8. Local Setup

## 8.1 Prerequisites

- Python 3.10+
- Java 17
- Android Studio (for app build/run)
- Gradle wrapper (already included)

## 8.2 Backend setup

From project root:

```bash
cd backend
python -m venv venv
source venv/Scripts/activate   # Windows Git Bash
pip install -r requirements.txt
uvicorn api_server:app --host 0.0.0.0 --port 8000 --reload
```

If you already have backend/venv configured, activate it and run only install/start commands.

## 8.3 Quick backend smoke test

```bash
curl -X POST "http://127.0.0.1:8000/predict" \
  -F "file=@/path/to/audio.wav"
```

## 8.4 Android app setup

1. Open the `mobile/` folder in Android Studio
2. Sync Gradle
3. Set API URL in `mobile/app/src/main/res/values/strings.xml` (api_base_url)
4. Build and run

CLI build option:

```bash
cd mobile
./gradlew :app:assembleDebug
```

Important base URL notes:

- Physical device + local backend: use your PC LAN IP (example: http://192.168.x.x:8000/)
- Android emulator + local backend: use http://10.0.2.2:8000/
- Deployed backend: use your public HTTPS URL

## 9. Model Training / Retraining

Dataset layout expected:

```text
dataset/
|-- real/
`-- fake/
```

Run training:

```bash
cd backend
source venv/Scripts/activate
python train_model.py \
  --dataset ../dataset \
  --model-out rf_model.pkl \
  --metrics-out model_metrics.json
```

Outputs:

- rf_model.pkl (required at runtime)
- model_metrics.json (optional evaluation artifact)

## 10. Deployment

Backend deployment files already included:

- backend/requirements.txt
- backend/Procfile

Procfile command:

```text
web: uvicorn api_server:app --host 0.0.0.0 --port $PORT
```

Typical cloud flow (Render/Railway/etc.):

1. Create service from repo
2. Set root directory to backend (if platform supports it)
3. Install command: pip install -r requirements.txt
4. Start command: from Procfile or equivalent uvicorn command
5. Test /predict and /docs

## 11. Testing Checklist

- Backend starts with no import/model errors
- /predict accepts valid audio and returns required fields
- /extract-features returns parsed metrics
- Android can upload and receive responses
- Recording flow creates WAV and uploads successfully
- UI shows verdict, confidence, reason, and error states correctly

## 12. Constraints and Known Limitations

- Internet connection is required for current app flow (backend inference)
- No direct phone call interception
- Accuracy depends on dataset quality and class balance
- Very noisy, clipped, or ultra-short audio can reduce reliability

## 13. Future Scope

- Real-time/streaming detection
- On-device inference (TFLite/ONNX)
- Authentication and rate limiting
- Monitoring dashboard and drift checks
- Better calibration + uncertainty handling

## 14. Core Files You Will Most Often Edit

- mobile/app/src/main/res/values/strings.xml (API base URL)
- backend/api_server.py (inference API)
- backend/feature_extraction.py (acoustic feature logic)
- backend/train_model.py (training pipeline)
- backend/requirements.txt (backend dependencies)

## 15. Notes

- This README is the primary project reference for setup, architecture, and operations.
