# GPI crop recognition 1.0.1

- Type: CropClassifier
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 17
- Dataset: Wikimedia Commons photos (free licences, CREDITS.csv), each checked by eye (REVIEW.csv); train side of data/crop/split (split.json, seed 1); 17 classes: 15 crops, other_plant, not_a_plant; head then fine-tuned last 40 layers
- Held-out images: 97 · accuracy **60.8%** · macro F1 0.586

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| rice | 3 | 0.750 | 1.000 | 0.857 |
| wheat | 6 | 0.714 | 0.833 | 0.769 |
| soybean | 2 | 0.000 | 0.000 | 0.000 |
| cotton | 6 | 0.500 | 0.500 | 0.500 |
| potato | 5 | 0.500 | 0.600 | 0.545 |
| barley | 7 | 0.833 | 0.714 | 0.769 |
| tea | 12 | 0.900 | 0.750 | 0.818 |
| rapeseed | 3 | 0.500 | 0.333 | 0.400 |
| tomato | 8 | 0.800 | 0.500 | 0.615 |
| cucumber | 8 | 0.600 | 0.375 | 0.462 |
| cabbage | 0 | 0.000 | 0.000 | 0.000 |
| eggplant | 3 | 0.375 | 1.000 | 0.545 |
| citrus | 7 | 1.000 | 0.714 | 0.833 |
| strawberry | 6 | 0.600 | 0.500 | 0.545 |
| banana | 5 | 0.429 | 0.600 | 0.500 |
| other_plant | 8 | 0.600 | 0.375 | 0.462 |
| not_a_plant | 8 | 0.750 | 0.750 | 0.750 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 21 | 95.2% |
| Possible | 42 | 69.0% |
| Unknown | 34 | 29.4% |

Most confident mistakes:

- `data/crop/split/train\barley\wc_Hordeum_vulgare-Orge_commune-_pi-20200730.jpg`: barley predicted as wheat (100%)
- `data/crop/split/train\wheat\wc_Wheat_Triticum_aestivum_field_near_Mantes-La-Jolie_le-de-Fra.jpg`: wheat predicted as barley (78%)
- `data/crop/split/train\banana\wc_Musa_acuminata_250548364.jpg`: banana predicted as eggplant (70%)
- `data/crop/split/train\strawberry\wc_Fragaria_ananassa_-_epoxy_resin_botanical_models_by_Sebastia.jpg`: strawberry predicted as wheat (69%)
- `data/crop/split/train\other_plant\wc_Weeds_in_a_Garden_in_urban_Taichung.jpg`: other_plant predicted as soybean (69%)
- `data/crop/split/train\cucumber\wc_Cucumber_leaves.jpg`: cucumber predicted as cabbage (65%)
- `data/crop/split/train\other_plant\wc_Amaranthus_retroflexus_full1.jpg`: other_plant predicted as eggplant (63%)
- `data/crop/split/train\cucumber\wc_Cucumis_sativus_in_Kaunas_01.jpg`: cucumber predicted as eggplant (63%)
- `data/crop/split/train\cucumber\wc_Cucumber_Seedling.jpg`: cucumber predicted as cotton (62%)
- `data/crop/split/train\other_plant\wc_Wild_garlic_pancakes.jpg`: other_plant predicted as not_a_plant (59%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
