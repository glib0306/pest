# GPI leaf symptom CNN 1.0.0

- Type: LeafSymptom
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 6
- Dataset: Wikimedia Commons photos (public domain, CC0, CC BY, CC BY-SA; CREDITS.csv), labels checked by eye (REVIEW.csv); train side of data/real/clean (split.json, seed 1)
- Field validation images: 109 · accuracy **81.7%** · macro F1 0.722

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| healthy | 27 | 0.742 | 0.852 | 0.793 |
| chlorosis | 8 | 0.625 | 0.625 | 0.625 |
| necrotic_spots | 23 | 0.826 | 0.826 | 0.826 |
| powdery_coating | 8 | 0.667 | 0.500 | 0.571 |
| chewing_holes | 9 | 0.667 | 0.444 | 0.533 |
| not_a_leaf | 34 | 0.971 | 1.000 | 0.986 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 32 | 84.4% |
| Possible | 26 | 69.2% |
| Unknown | 51 | 86.3% |

Most confident mistakes:

- `data/real/clean/test\necrotic_spots\wc_Cordana_leaf_spot_by_Cordana_musae.jpg`: necrotic_spots predicted as healthy (93%)
- `data/real/clean/test\chewing_holes\wc_Skeltenoized_Leaf.jpg`: chewing_holes predicted as healthy (93%)
- `data/real/clean/test\necrotic_spots\wc_Septoria-tritici.jpg`: necrotic_spots predicted as healthy (88%)
- `data/real/clean/test\powdery_coating\wc_Begonia_Powdery_mildew_16112475571.jpg`: powdery_coating predicted as necrotic_spots (83%)
- `data/real/clean/test\chewing_holes\wc_Unidentified_Caterpillars_feeding_on_Large_Fever-Berry_Croto.jpg`: chewing_holes predicted as powdery_coating (81%)
- `data/real/clean/test\necrotic_spots\wc_Cercospora_microsora_3_beentree.jpg`: necrotic_spots predicted as chewing_holes (78%)
- `data/real/clean/test\chewing_holes\wc_Lilioceris_cheni_leaf_damage_338708632.jpg`: chewing_holes predicted as powdery_coating (74%)
- `data/real/clean/test\powdery_coating\wc_Begonia_Powdery_mildew_16113650652.jpg`: powdery_coating predicted as not_a_leaf (69%)
- `data/real/clean/test\chewing_holes\wc_Radieschen-Schnecken_Befall-1-Josef_Schlaghecken.jpg`: chewing_holes predicted as healthy (66%)
- `data/real/clean/test\chewing_holes\wc_Radieschen-Schnecken_Befall-2-Josef_Schlaghecken.jpg`: chewing_holes predicted as healthy (64%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
