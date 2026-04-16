from pathlib import Path
import argparse
import json

import joblib
import numpy as np
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix
from sklearn.model_selection import train_test_split

from feature_extraction import extract_model_features


def load_dataset(dataset_dir: Path):
    real_dir = dataset_dir / "real"
    fake_dir = dataset_dir / "fake"
    if not real_dir.exists() or not fake_dir.exists():
        raise FileNotFoundError("Expected dataset/real and dataset/fake directories")

    records = []
    for path in sorted(real_dir.glob("*")):
        if path.is_file():
            records.append((path, 0))
    for path in sorted(fake_dir.glob("*")):
        if path.is_file():
            records.append((path, 1))

    if not records:
        raise ValueError("No files found in dataset directories")

    x, y, failed = [], [], []
    for path, label in records:
        try:
            x.append(extract_model_features(str(path)).reshape(-1))
            y.append(label)
        except Exception as exc:
            failed.append({"file": str(path), "error": str(exc)})

    if not x:
        raise RuntimeError("Feature extraction failed for all files")

    return np.vstack(x), np.array(y, dtype=np.int64), failed, len(records)


def main():
    parser = argparse.ArgumentParser(description="Train deepfake audio RF model")
    parser.add_argument("--dataset", default="../dataset", help="Path to dataset root")
    parser.add_argument("--model-out", default="rf_model.pkl", help="Output model path")
    parser.add_argument("--metrics-out", default="model_metrics.json", help="Output metrics json path")
    parser.add_argument("--test-size", type=float, default=0.2, help="Holdout test ratio")
    parser.add_argument("--seed", type=int, default=42, help="Random seed")
    args = parser.parse_args()

    dataset_dir = Path(args.dataset).resolve()
    model_out = Path(args.model_out).resolve()
    metrics_out = Path(args.metrics_out).resolve()

    x, y, failed, total_files = load_dataset(dataset_dir)

    x_train, x_test, y_train, y_test = train_test_split(
        x,
        y,
        test_size=args.test_size,
        random_state=args.seed,
        stratify=y,
    )

    model = RandomForestClassifier(
        n_estimators=300,
        max_depth=None,
        min_samples_split=2,
        min_samples_leaf=1,
        class_weight="balanced",
        random_state=args.seed,
        n_jobs=-1,
    )
    model.fit(x_train, y_train)

    y_pred = model.predict(x_test)
    acc = accuracy_score(y_test, y_pred)
    cm = confusion_matrix(y_test, y_pred, labels=[0, 1])
    report = classification_report(y_test, y_pred, target_names=["real", "fake"], output_dict=True)

    joblib.dump(model, model_out)

    metrics = {
        "total_files_discovered": total_files,
        "files_used": int(x.shape[0]),
        "files_failed": len(failed),
        "test_size": args.test_size,
        "seed": args.seed,
        "accuracy": acc,
        "confusion_matrix": cm.tolist(),
        "classification_report": report,
        "failed_samples_preview": failed[:10],
    }
    metrics_out.write_text(json.dumps(metrics, indent=2), encoding="utf-8")

    print(json.dumps(metrics, indent=2))


if __name__ == "__main__":
    main()
