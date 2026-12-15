# GPI leaf symptom baseline 1.0.0

- Type: LeafSymptom
- Features: gpi-feat-v2 · MLP 64 -> 48 -> 6 x 5 (ensemble, mean of probabilities)
- Dataset: Synthetic starter set: 3,600 rendered leaf photos (6 classes x 600, study.py synth --per-class 600 --seed 1), 3 augmented variants per training photo. No field photos yet: real-world accuracy is unknown until re-studied with labelled field photos.
- Validation images: 707 · accuracy **97.9%** · macro F1 0.979

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| healthy | 128 | 0.984 | 0.977 | 0.980 |
| chlorosis | 112 | 0.982 | 0.982 | 0.982 |
| necrotic_spots | 118 | 0.959 | 1.000 | 0.979 |
| powdery_coating | 123 | 0.968 | 0.992 | 0.980 |
| chewing_holes | 116 | 0.991 | 0.957 | 0.974 |
| not_a_leaf | 110 | 0.991 | 0.964 | 0.977 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 561 | 99.1% |
| Possible | 39 | 76.9% |
| Unknown | 107 | 99.1% |

Most confident mistakes:

- `not_a_leaf/syn_not_a_leaf_0245.jpg`: not_a_leaf predicted as chewing_holes (98%)
- `chewing_holes/syn_chewing_holes_0290.jpg`: chewing_holes predicted as necrotic_spots (93%)
- `chewing_holes/syn_chewing_holes_0451.jpg`: chewing_holes predicted as necrotic_spots (89%)
- `chlorosis/syn_chlorosis_0403.jpg`: chlorosis predicted as healthy (88%)
- `chewing_holes/syn_chewing_holes_0281.jpg`: chewing_holes predicted as necrotic_spots (85%)
- `healthy/syn_healthy_0040.jpg`: healthy predicted as chlorosis (77%)
- `chewing_holes/syn_chewing_holes_0294.jpg`: chewing_holes predicted as necrotic_spots (72%)
- `healthy/syn_healthy_0451.jpg`: healthy predicted as powdery_coating (71%)
- `powdery_coating/syn_powdery_coating_0255.jpg`: powdery_coating predicted as healthy (68%)
- `not_a_leaf/syn_not_a_leaf_0129.jpg`: not_a_leaf predicted as powdery_coating (66%)

Results are preliminary. Validate on real field photos and have an expert confirm identifications.
