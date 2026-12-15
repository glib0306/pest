# GPI crop recognition 1.1.0

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 23
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split_v11 (split of v1.0.1 extended with new photos, extend.json, seed 1); 23 classes: 21 crops, other_plant, not_a_plant; head then fine-tuned last 40 layers
- Evaluation images: 187 · accuracy **67.9%** · macro F1 0.678

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 11 | 0.769 | 0.909 | 0.833 |
| wheat | 10 | 0.875 | 0.700 | 0.778 |
| maize | 0 | 0.000 | 0.000 | 0.000 |
| soybean | 7 | 0.600 | 0.429 | 0.500 |
| cotton | 11 | 0.700 | 0.636 | 0.667 |
| potato | 10 | 0.714 | 0.500 | 0.588 |
| barley | 7 | 1.000 | 0.429 | 0.600 |
| sugarcane | 0 | 0.000 | 0.000 | 0.000 |
| tea | 16 | 0.688 | 0.688 | 0.688 |
| rapeseed | 11 | 0.875 | 0.636 | 0.737 |
| tomato | 8 | 0.500 | 0.250 | 0.333 |
| cucumber | 10 | 0.500 | 0.600 | 0.545 |
| cabbage | 6 | 0.600 | 1.000 | 0.750 |
| pepper | 0 | 0.000 | 0.000 | 0.000 |
| eggplant | 11 | 0.700 | 0.636 | 0.667 |
| apple | 0 | 0.000 | 0.000 | 0.000 |
| citrus | 13 | 0.818 | 0.692 | 0.750 |
| grape | 0 | 0.000 | 0.000 | 0.000 |
| strawberry | 7 | 0.667 | 0.571 | 0.615 |
| mulberry | 0 | 0.000 | 0.000 | 0.000 |
| banana | 9 | 1.000 | 0.778 | 0.875 |
| other_plant | 16 | 0.667 | 0.750 | 0.706 |
| not_a_plant | 24 | 0.913 | 0.875 | 0.894 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 56 | 96.4% |
| Possible | 44 | 84.1% |
| Unknown | 87 | 41.4% |

Most confident mistakes:

- `data/crop/split/test\tea\wc_Camellia_sinensis_14334190577.jpg`: tea predicted as cotton (88%)
- `data/crop/split/test\other_plant\wc_Allium_canadense_meadow_garlic_Foster_RI_32127998586.jpg`: other_plant predicted as cotton (86%)
- `data/crop/split/test\citrus\wc_Rainy_lime_leaves.jpg`: citrus predicted as tea (70%)
- `data/crop/split/test\barley\wc_.jpg`: barley predicted as wheat (67%)
- `data/crop/split/test\cotton\wc_Gossypium_hirsutum_Frutigen_1.jpg`: cotton predicted as cucumber (66%)
- `data/crop/split/test\wheat\wc_Winther_wheat_of_phosphorus_deficiency_symptoms_on_leaves.jpg`: wheat predicted as sugarcane (66%)
- `data/crop/split/test\banana\wc_Musa_paradisiaca_var_sapientum_Costa_Rica_0zz.jpg`: banana predicted as not_a_plant (57%)
- `data/crop/split/test\not_a_plant\wc_Sand_and_Gravel_Processing_Faciliy.jpg`: not_a_plant predicted as rapeseed (51%)
- `data/crop/split/test\other_plant\wc_Wild_Garlic_of_Tamilnadu.jpg`: other_plant predicted as cabbage (51%)
- `data/crop/split/test\tomato\wc_Tomato_Plant_5_2012-07-28.jpg`: tomato predicted as soybean (49%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
