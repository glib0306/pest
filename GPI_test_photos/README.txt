GPI test photos
===============

43 real photos from Wikimedia Commons, all freely licensed (public domain, CC0, CC BY or CC BY-SA).
Author, licence and source page for each photo are in CREDITS.csv. Keep that file with the photos
if you share them: the CC licences require the credit.

Folders = what the photo shows (checked by eye, not by an expert):
  necrotic_spots/   brown or black leaf spots (bacterial leaf spot, Cercospora, Septoria)  8
  powdery_coating/  powdery mildew                                                          7
  chewing_holes/    holes from caterpillars, beetles and snails                             6
  chlorosis/        yellowing, iron or nutrient deficiency                                  5
  healthy/          healthy leaves and plants                                               7
  not_a_leaf/       gravel, wood, tools (the app should answer "not a leaf")                8
  weeds/            weed seedlings on soil (for Field analysis > Weed cover)                2

How to test on the phone
  1. Copy this folder to the phone (USB: Internal storage > Download).
  2. GPI > Detect > choose a photo from the gallery > Analyze with local AI.
  3. Compare the "Leaf symptom" card and the boxes under "Where on the photo" with the folder name.
  4. Field analysis > Damage analysis or Weed cover: use the chewing_holes and weeds photos.
No free sticky-trap photos were found; photograph a real yellow sticky trap to test Trap insect count.

What to expect (measured on 2026-12-13)
  The preinstalled model was trained on synthetic (computer-drawn) leaves only.
  On these real photos it is right only about 4 times in 10 (41.5 %).
  This is the known gap "field accuracy unknown" (docs/iso/10_Nonconformities_and_Actions.md, NC-06), now measured.
  So the app treats it as NOT field-validated:
    - the leaf-symptom result never says "Likely" (at most "Possible, please verify") and shows a warning;
    - it counts for half in the candidate ranking;
    - "Where on the photo" says symptom areas are shown only for validated models (no boxes).
  Expect wrong symptom answers on many of these photos: that is what this test is for.
  Boxes and "Likely" come back automatically for a model that passes
    python study.py validate --model <model> --data <real expert-labelled photos>
  (at least 100 photos, 10 per class, 85 % accuracy, 90 % of "Likely" answers right).
  Re-train with real, expert-labelled photos first (self-study: import-gpi, restudy).
  Do not use these photos for training if you want to keep them as a fair test set.
