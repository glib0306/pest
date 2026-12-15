# GPI leaf symptom CNN 1.0.0

- Type: LeafSymptom
- Features: None · MobileNetV3Large (ImageNet) -> global average pool -> dropout 0.30 -> dense 6
- Dataset: Wikimedia Commons photos (public domain, CC0, CC BY, CC BY-SA; CREDITS.csv), labels checked by eye (REVIEW.csv); train side of data/real/clean (split.json, seed 1)
- Held-out images: 43 · accuracy **79.1%** · macro F1 0.688

| Class | Images | Precision | Recall | F1 |
|---|---:|---:|---:|---:|
| healthy | 14 | 0.786 | 0.786 | 0.786 |
| chlorosis | 4 | 0.500 | 0.250 | 0.333 |
| necrotic_spots | 9 | 0.800 | 0.889 | 0.842 |
| powdery_coating | 4 | 0.600 | 0.750 | 0.667 |
| chewing_holes | 2 | 0.500 | 0.500 | 0.500 |
| not_a_leaf | 10 | 1.000 | 1.000 | 1.000 |

Confidence levels as the app shows them:

| Level | Images | Correct |
|---|---:|---:|
| Likely | 13 | 100.0% |
| Possible | 16 | 50.0% |
| Unknown | 14 | 92.9% |

Most confident mistakes:

- `data/real/clean/train\healthy\wc_Leaf_of_Castor_bean_plant.jpg`: healthy predicted as chlorosis (77%)
- `data/real/clean/train\chlorosis\wc_Tobacco_vein_mottling_virus_TVMV.jpg`: chlorosis predicted as necrotic_spots (65%)
- `data/real/clean/train\healthy\wc_Starr-131002-2371-Cucurbita_moschata-leaves-Hawea_Pl_Olinda-.jpg`: healthy predicted as powdery_coating (63%)
- `data/real/clean/train\chewing_holes\wc_Beta_vulgaris_R_benerdfloh-Chaetocnema-2-Josef_Schlaghecken.jpg`: chewing_holes predicted as necrotic_spots (60%)
- `data/real/clean/train\necrotic_spots\wc_Cucurbita_Septoria_Blattflecken-2-_Septoria_cucurbitacearum_.jpg`: necrotic_spots predicted as powdery_coating (59%)
- `data/real/clean/train\healthy\wc_Fresh_strawberry_resting_on_vibrant_green_leaves_in_a_garden.jpg`: healthy predicted as chewing_holes (57%)
- `data/real/clean/train\powdery_coating\wc_K_rbis-Cucurbita-Echter_Mehltau-Golovinomyces-4-JS.jpg`: powdery_coating predicted as healthy (56%)
- `data/real/clean/train\chlorosis\wc_K-deficient_dry_bean_2_2012_02_16_Cedara_037.jpg`: chlorosis predicted as healthy (56%)
- `data/real/clean/train\chlorosis\wc_Chlorotic_lemon_tree_leaf_01.jpg`: chlorosis predicted as healthy (47%)

Results are preliminary. Validate on real, labelled field photos before relying on them.
