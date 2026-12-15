# GPI crop recognition 1.1.0

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 23
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split_v11 (split of v1.0.1 extended with new photos, extend.json, seed 1); 23 classes: 21 crops, other_plant, not_a_plant; head then fine-tuned last 40 layers
- Evaluation images: 221 · accuracy **63.8%** · macro F1 0.576

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 11 | 0.714 | 0.909 | 0.800 |
| wheat | 10 | 0.875 | 0.700 | 0.778 |
| maize | 5 | 0.250 | 0.400 | 0.308 |
| soybean | 7 | 0.429 | 0.429 | 0.429 |
| cotton | 11 | 0.700 | 0.636 | 0.667 |
| potato | 10 | 0.556 | 0.500 | 0.526 |
| barley | 7 | 1.000 | 0.429 | 0.600 |
| sugarcane | 4 | 0.500 | 0.500 | 0.500 |
| tea | 16 | 0.611 | 0.688 | 0.647 |
| rapeseed | 11 | 0.778 | 0.636 | 0.700 |
| tomato | 8 | 0.500 | 0.250 | 0.333 |
| cucumber | 10 | 0.500 | 0.600 | 0.545 |
| cabbage | 6 | 0.600 | 1.000 | 0.750 |
| pepper | 5 | 0.667 | 0.400 | 0.500 |
| eggplant | 11 | 0.583 | 0.636 | 0.609 |
| apple | 5 | 0.400 | 0.400 | 0.400 |
| citrus | 13 | 0.692 | 0.692 | 0.692 |
| grape | 6 | 0.385 | 0.833 | 0.526 |
| strawberry | 7 | 0.667 | 0.571 | 0.615 |
| mulberry | 4 | 0.000 | 0.000 | 0.000 |
| banana | 9 | 0.778 | 0.778 | 0.778 |
| other_plant | 21 | 0.684 | 0.619 | 0.650 |
| not_a_plant | 24 | 0.913 | 0.875 | 0.894 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 58 | 96.5% |
| Possible | 55 | 76.4% |
| Unknown | 108 | 39.8% |

Most confident mistakes:

- `data/crop/split_v11/test\tea\wc_Camellia_sinensis_14334190577.jpg`: tea predicted as cotton (88%)
- `data/crop/split_v11/test\other_plant\wc_Allium_canadense_meadow_garlic_Foster_RI_32127998586.jpg`: other_plant predicted as cotton (86%)
- `data/crop/split_v11/test\pepper\wc_Chili_plant_with_pepper.jpg`: pepper predicted as eggplant (74%)
- `data/crop/split_v11/test\mulberry\wc_Mycosphaerella_mori_3.jpg`: mulberry predicted as soybean (73%)
- `data/crop/split_v11/test\citrus\wc_Rainy_lime_leaves.jpg`: citrus predicted as tea (70%)
- `data/crop/split_v11/test\barley\wc_.jpg`: barley predicted as wheat (67%)
- `data/crop/split_v11/test\cotton\wc_Gossypium_hirsutum_Frutigen_1.jpg`: cotton predicted as cucumber (66%)
- `data/crop/split_v11/test\wheat\wc_Winther_wheat_of_phosphorus_deficiency_symptoms_on_leaves.jpg`: wheat predicted as sugarcane (66%)
- `data/crop/split_v11/test\grape\wc_Colored.jpg`: grape predicted as apple (61%)
- `data/crop/split_v11/test\banana\wc_Musa_paradisiaca_var_sapientum_Costa_Rica_0zz.jpg`: banana predicted as not_a_plant (57%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
