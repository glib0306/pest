# GPI crop recognition 1.2.0

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 23
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split_v12 (split of v1.1.0 extended with more tomato and mulberry photos, extend.json, seed 1); 23 classes: 21 crops, other_plant, not_a_plant; head then fine-tuned last 40 layers
- Held-out images: 126 · accuracy **54.8%** · macro F1 0.519

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 3 | 0.500 | 0.667 | 0.571 |
| wheat | 6 | 0.667 | 0.667 | 0.667 |
| maize | 2 | 0.286 | 1.000 | 0.444 |
| soybean | 2 | 0.000 | 0.000 | 0.000 |
| cotton | 6 | 0.500 | 0.500 | 0.500 |
| potato | 5 | 0.400 | 0.400 | 0.400 |
| barley | 7 | 0.714 | 0.714 | 0.714 |
| sugarcane | 1 | 1.000 | 1.000 | 1.000 |
| tea | 12 | 0.889 | 0.667 | 0.762 |
| rapeseed | 3 | 0.500 | 0.333 | 0.400 |
| tomato | 13 | 0.750 | 0.462 | 0.571 |
| cucumber | 8 | 0.273 | 0.375 | 0.316 |
| cabbage | 0 | 0.000 | 0.000 | 0.000 |
| pepper | 4 | 0.000 | 0.000 | 0.000 |
| eggplant | 3 | 0.500 | 1.000 | 0.667 |
| apple | 1 | 0.333 | 1.000 | 0.500 |
| citrus | 7 | 0.714 | 0.714 | 0.714 |
| grape | 3 | 0.200 | 0.333 | 0.250 |
| strawberry | 6 | 0.500 | 0.500 | 0.500 |
| mulberry | 9 | 1.000 | 0.111 | 0.200 |
| banana | 5 | 0.833 | 1.000 | 0.909 |
| other_plant | 12 | 0.500 | 0.500 | 0.500 |
| not_a_plant | 8 | 0.778 | 0.875 | 0.824 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 22 | 86.4% |
| Possible | 33 | 75.8% |
| Unknown | 71 | 35.2% |

Most confident mistakes:

- `data/crop/split_v12/train\barley\wc_Hordeum_vulgare-Orge_commune-_pi-20200730.jpg`: barley predicted as wheat (99%)
- `data/crop/split_v12/train\mulberry\wc_Starr-070906-8572-Morus_alba-leaf-Kula_Ace_Hardware_and_Nurs.jpg`: mulberry predicted as cucumber (94%)
- `data/crop/split_v12/train\mulberry\wc_Starr_070906-8572_Morus_alba.jpg`: mulberry predicted as cucumber (94%)
- `data/crop/split_v12/train\other_plant\wc_Wild_garlic_pancakes.jpg`: other_plant predicted as not_a_plant (78%)
- `data/crop/split_v12/train\grape\wc_Raisinvougeot.jpg`: grape predicted as cucumber (76%)
- `data/crop/split_v12/train\cucumber\wc_Cucumber_leaves.jpg`: cucumber predicted as cabbage (76%)
- `data/crop/split_v12/train\pepper\wc_Ornamental_chilli_at_lalbagh_7459.jpg`: pepper predicted as other_plant (66%)
- `data/crop/split_v12/train\other_plant\wc_Taraxacum_officinale_bracts1_16375932542.jpg`: other_plant predicted as cucumber (65%)
- `data/crop/split_v12/train\strawberry\wc_De_Wijk_NL_04_Oct_2020_-_79.jpg`: strawberry predicted as cucumber (61%)
- `data/crop/split_v12/train\tomato\wc_Tomato_plant_leaves.jpg`: tomato predicted as cotton (60%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
