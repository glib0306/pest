# GPI crop recognition 1.0.0

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 17
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split (split.json, seed 1); 17 classes: 15 crops, other_plant, not_a_plant
- Held-out images: 97 · accuracy **60.8%** · macro F1 0.597

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 3 | 1.000 | 1.000 | 1.000 |
| wheat | 6 | 0.714 | 0.833 | 0.769 |
| soybean | 2 | 0.000 | 0.000 | 0.000 |
| cotton | 6 | 0.600 | 0.500 | 0.545 |
| potato | 5 | 0.375 | 0.600 | 0.462 |
| barley | 7 | 0.833 | 0.714 | 0.769 |
| tea | 12 | 0.900 | 0.750 | 0.818 |
| rapeseed | 3 | 0.667 | 0.667 | 0.667 |
| tomato | 8 | 0.714 | 0.625 | 0.667 |
| cucumber | 8 | 0.750 | 0.375 | 0.500 |
| cabbage | 0 | 0.000 | 0.000 | 0.000 |
| eggplant | 3 | 0.250 | 0.667 | 0.364 |
| citrus | 7 | 1.000 | 0.714 | 0.833 |
| strawberry | 6 | 0.500 | 0.333 | 0.400 |
| banana | 5 | 0.429 | 0.600 | 0.500 |
| other_plant | 8 | 0.750 | 0.375 | 0.500 |
| not_a_plant | 8 | 0.750 | 0.750 | 0.750 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 16 | 93.8% |
| Possible | 48 | 68.8% |
| Unknown | 33 | 33.3% |

Most confident mistakes:

- `data/crop/split/train\barley\wc_Hordeum_vulgare-Orge_commune-_pi-20200730.jpg`: barley predicted as wheat (100%)
- `data/crop/split/train\strawberry\wc_Fragaria_ananassa_-_epoxy_resin_botanical_models_by_Sebastia.jpg`: strawberry predicted as wheat (74%)
- `data/crop/split/train\wheat\wc_Wheat_Triticum_aestivum_field_near_Mantes-La-Jolie_le-de-Fra.jpg`: wheat predicted as barley (73%)
- `data/crop/split/train\other_plant\wc_Amaranthus_retroflexus_full1.jpg`: other_plant predicted as eggplant (71%)
- `data/crop/split/train\banana\wc_Musa_acuminata_250548364.jpg`: banana predicted as eggplant (68%)
- `data/crop/split/train\cucumber\wc_Cucumber_leaves.jpg`: cucumber predicted as cabbage (64%)
- `data/crop/split/train\not_a_plant\wc_Kongensbro_gravel_pit_2014-09-17.jpg`: not_a_plant predicted as banana (63%)
- `data/crop/split/train\cucumber\wc_Cucumis_sativus_in_Kaunas_01.jpg`: cucumber predicted as eggplant (62%)
- `data/crop/split/train\barley\wc_Texel_-_Den_Hoorn_-_Mokweg_-_Barley_Hordeum_vulgare_field_02.jpg`: barley predicted as rapeseed (60%)
- `data/crop/split/train\other_plant\wc_Wild_garlic_pancakes.jpg`: other_plant predicted as not_a_plant (59%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
