# GPI crop recognition 1.1.0

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 23
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split_v11 (split of v1.0.1 extended with new photos, extend.json, seed 1); 23 classes: 21 crops, other_plant, not_a_plant; head then fine-tuned last 40 layers
- Held-out images: 118 · accuracy **63.6%** · macro F1 0.601

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 3 | 0.667 | 0.667 | 0.667 |
| wheat | 6 | 0.500 | 0.500 | 0.500 |
| maize | 2 | 0.400 | 1.000 | 0.571 |
| soybean | 2 | 0.000 | 0.000 | 0.000 |
| cotton | 6 | 1.000 | 0.667 | 0.800 |
| potato | 5 | 0.750 | 0.600 | 0.667 |
| barley | 7 | 0.750 | 0.857 | 0.800 |
| sugarcane | 1 | 1.000 | 1.000 | 1.000 |
| tea | 12 | 0.846 | 0.917 | 0.880 |
| rapeseed | 3 | 1.000 | 0.333 | 0.500 |
| tomato | 8 | 0.833 | 0.625 | 0.714 |
| cucumber | 8 | 0.417 | 0.625 | 0.500 |
| cabbage | 0 | 0.000 | 0.000 | 0.000 |
| pepper | 4 | 1.000 | 0.250 | 0.400 |
| eggplant | 3 | 0.333 | 1.000 | 0.500 |
| apple | 1 | 0.333 | 1.000 | 0.500 |
| citrus | 7 | 0.857 | 0.857 | 0.857 |
| grape | 3 | 1.000 | 0.333 | 0.500 |
| strawberry | 6 | 0.500 | 0.333 | 0.400 |
| mulberry | 6 | 1.000 | 0.167 | 0.286 |
| banana | 5 | 0.800 | 0.800 | 0.800 |
| other_plant | 12 | 0.500 | 0.500 | 0.500 |
| not_a_plant | 8 | 0.875 | 0.875 | 0.875 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 21 | 81.0% |
| Possible | 43 | 79.1% |
| Unknown | 54 | 44.4% |

Most confident mistakes:

- `data/crop/split_v11/train\barley\wc_Hordeum_vulgare-Orge_commune-_pi-20200730.jpg`: barley predicted as wheat (98%)
- `data/crop/split_v11/train\mulberry\wc_Starr-070906-8572-Morus_alba-leaf-Kula_Ace_Hardware_and_Nurs.jpg`: mulberry predicted as cucumber (94%)
- `data/crop/split_v11/train\mulberry\wc_Starr_070906-8572_Morus_alba.jpg`: mulberry predicted as cucumber (94%)
- `data/crop/split_v11/train\other_plant\wc_Wild_garlic_pancakes.jpg`: other_plant predicted as not_a_plant (84%)
- `data/crop/split_v11/train\grape\wc_Raisinvougeot.jpg`: grape predicted as cucumber (62%)
- `data/crop/split_v11/train\other_plant\wc_Taraxacum_officinale_bracts1_16375932542.jpg`: other_plant predicted as cucumber (60%)
- `data/crop/split_v11/train\not_a_plant\wc_Kongensbro_gravel_pit_2014-09-17.jpg`: not_a_plant predicted as banana (58%)
- `data/crop/split_v11/train\banana\wc_Musa_acuminata_250548364.jpg`: banana predicted as eggplant (58%)
- `data/crop/split_v11/train\pepper\wc_Ornamental_chilli_at_lalbagh_7459.jpg`: pepper predicted as other_plant (57%)
- `data/crop/split_v11/train\wheat\wc_Triticum_aestivum_107259171.jpg`: wheat predicted as barley (56%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
