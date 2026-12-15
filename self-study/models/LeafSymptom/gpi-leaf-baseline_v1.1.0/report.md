# GPI leaf symptom baseline 1.1.0

- Type: LeafSymptom
- Features: gpi-feat-v2 · MLP 64 -> 48 -> 6 x 5 (ensemble, mean of probabilities)
- Dataset: Synthetic: 600 whole-leaf images and 600 localiser window crops per class (python study.py synth --per-class 600 --windows 600)
- Validation images: 1393 · accuracy **96.7%** · macro F1 0.967

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| healthy | 231 | 0.978 | 0.957 | 0.967 |
| chlorosis | 229 | 0.978 | 0.983 | 0.980 |
| necrotic_spots | 249 | 0.964 | 0.964 | 0.964 |
| powdery_coating | 237 | 0.970 | 0.958 | 0.964 |
| chewing_holes | 211 | 0.944 | 0.967 | 0.956 |
| not_a_leaf | 236 | 0.966 | 0.975 | 0.971 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 1068 | 98.6% |
| Possible | 81 | 75.3% |
| Unknown | 244 | 95.5% |

Most confident mistakes:

- `healthy/win_healthy_0166.jpg`: healthy predicted as chlorosis (100%)
- `powdery_coating/win_powdery_coating_0177.jpg`: powdery_coating predicted as healthy (98%)
- `chlorosis/win_chlorosis_0144.jpg`: chlorosis predicted as necrotic_spots (97%)
- `not_a_leaf/syn_not_a_leaf_0245.jpg`: not_a_leaf predicted as chewing_holes (97%)
- `chlorosis/syn_chlorosis_0403.jpg`: chlorosis predicted as healthy (96%)
- `chewing_holes/syn_chewing_holes_0281.jpg`: chewing_holes predicted as necrotic_spots (95%)
- `healthy/win_healthy_0017.jpg`: healthy predicted as chewing_holes (94%)
- `chewing_holes/syn_chewing_holes_0290.jpg`: chewing_holes predicted as necrotic_spots (94%)
- `chewing_holes/syn_chewing_holes_0451.jpg`: chewing_holes predicted as necrotic_spots (93%)
- `necrotic_spots/win_necrotic_spots_0338.jpg`: necrotic_spots predicted as chewing_holes (92%)

Results are preliminary. Validate on real field photos and have an expert confirm identifications.
