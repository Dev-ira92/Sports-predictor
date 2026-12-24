"""Leakage-safe, per-sport online temperature calibration."""
import math


def _normalize(values):
    clipped = [max(1e-12, float(v)) for v in values]
    total = sum(clipped)
    return [v / total for v in clipped]


def _temperature_scale(probabilities, temperature):
    probs = _normalize(probabilities)
    logits = [math.log(p) / temperature for p in probs]
    peak = max(logits)
    exps = [math.exp(max(-60.0, value - peak)) for value in logits]
    total = sum(exps)
    return [value / total for value in exps]


def _log_loss(rows, temperature):
    total = 0.0
    for probabilities, actual in rows:
        scaled = _temperature_scale(probabilities, temperature)
        total -= math.log(max(1e-15, scaled[int(actual)]))
    return total / len(rows) if rows else float("inf")


def calibrate_probabilities(probabilities, history, min_samples=80):
    """Apply temperature scaling only when it improves a later holdout window.

    `history` must contain only outcomes known before the current prediction,
    each as {"probs": [...], "actual": index}. The newest 25% is held out;
    the temperature is fit on the earlier 75%. A neutral temperature is used
    until enough prior observations exist or holdout loss does not improve.
    """
    raw = _normalize(probabilities)
    valid = []
    for row in history or []:
        try:
            p = _normalize(row["probs"])
            actual = int(row["actual"])
            if len(p) == len(raw) and 0 <= actual < len(p):
                valid.append((p, actual))
        except (KeyError, TypeError, ValueError, ZeroDivisionError):
            continue
    meta = {"temperature": 1.0, "samples": len(valid), "applied": False}
    if len(valid) < min_samples:
        return raw, meta

    split = max(1, int(len(valid) * 0.75))
    train, validation = valid[:split], valid[split:]
    if len(validation) < 15:
        return raw, meta
    candidates = [round(0.60 + i * 0.05, 2) for i in range(29)]
    best = min(candidates, key=lambda t: _log_loss(train, t))
    baseline_loss = _log_loss(validation, 1.0)
    calibrated_loss = _log_loss(validation, best)
    # Require a small but real holdout gain; avoid deploying noisy fits.
    if best != 1.0 and calibrated_loss + 0.002 < baseline_loss:
        meta.update({"temperature": best, "applied": True,
                     "validation_log_loss_before": round(baseline_loss, 6),
                     "validation_log_loss_after": round(calibrated_loss, 6)})
        return _temperature_scale(raw, best), meta
    meta.update({"validation_log_loss_before": round(baseline_loss, 6),
                 "validation_log_loss_after": round(calibrated_loss, 6)})
    return raw, meta


def add_calibration_result(history, probabilities, actual, limit=500):
    """Append a completed, previously issued raw forecast; retain bounded history."""
    if probabilities is None:
        return history
    try:
        probs = _normalize(probabilities)
        actual = int(actual)
        if not 0 <= actual < len(probs):
            return history
    except (TypeError, ValueError, ZeroDivisionError):
        return history
    rows = list(history or [])
    rows.append({"probs": [round(p, 8) for p in probs], "actual": actual})
    return rows[-limit:]
