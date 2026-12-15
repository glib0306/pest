# gpi-crop-cnn v1.2.0: not bundled (2026-12-14)

v1.2.0 was trained on data/crop/split_v12 (v1.1.0 split extended with more tomato and mulberry photos).
Rule: bundle only if it is at least as good overall and on 'Likely' precision, and tomato and mulberry improve.

Same test set (data/crop/split_v12/test, 232 photos):

| Model  | Accuracy | Macro F1 | 'Likely' right | Tomato | Mulberry |
|--------|----------|----------|----------------|--------|----------|
| v1.1.0 | 62.5 %   | 0.577    | 96.6 % of 59   | 0.40   | 0.00 / 8 |
| v1.2.0 | 59.9 %   | 0.544    | 94.7 % of 57   | 0.47   | 0.00 / 8 |

v1.2.0 is worse overall and on 'Likely' precision, and mulberry does not improve, so v1.1.0 stays in the app.
More mulberry photos are needed (40 in training did not help); on-phone self-study (Teach GPI) lets a user
teach their own crop photos meanwhile.
