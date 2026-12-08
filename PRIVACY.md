# Privacy

A licence plate indirectly identifies the vehicle's keeper, so in the EU it is personal data
(GDPR Art. 4(1)); in Algeria, Law 18-07 of 10 June 2018 on the protection of personal data applies. This page records what the app does with it and what a deployer must still do.

## What the app does

| Data | Where | Default | Control |
| --- | --- | --- | --- |
| Locked plate text, region, confidence, time | Room DB in app storage | Kept 30 days | Settings → retention (7/30/90 days or never); delete all |
| Rectified plate crop (JPEG, 128×64) | `noBackupFilesDir/crops` | Kept with its record | Deleted with the record (manual, retention, delete all) |
| Hard-case images for retraining | `noBackupFilesDir/hard_cases` | **Off** | Settings switch (opt-in) + "Delete collected images"; max 500 files |
| Labelled samples (Photo tab → Save) | `noBackupFilesDir/samples/<id>/` (photo, crop, `label.json`) | Only when the user saves one | Exported as a zip through the share sheet; deleted with the app |
| Location | Not collected | — | No location permission is requested |

- All processing is on device. The app has no network permission: onnxruntime-android and media3 merge in INTERNET / ACCESS_NETWORK_STATE, which the app manifest removes (`tools:node="remove"`), and CI fails if either reappears.
- Nothing is backed up or transferred to a new device (`allowBackup=false`, `backup_rules.xml` excludes every domain).
- Data leaves the device only when the user shares a CSV export (plate, region, confidence, UTC time) or a labelled-sample zip (full photos: they show cars, people and places).
- Android file-based encryption protects app storage at rest; the database is not additionally encrypted.

## Training data on the development machine

Plate photos used for training live only in `ml-platform/raw_data/` (gitignored) and in a private Drive folder. EXIF (including GPS) is stripped when photos are normalised. Nothing from `raw_data/` or `datasets/` is committed.

## What a deployer must do before collecting plates from the public (docs/history/REMEDIATION_PLAN.md, decision D6)

- [ ] Identify the controller and the lawful basis (Art. 6) for scanning plates in the intended setting.
- [ ] Run a DPIA (Art. 35): systematic monitoring of publicly accessible areas is a listed trigger.
- [ ] Inform people where scanning happens (Art. 13) and set retention to the shortest period that meets the purpose.
- [ ] For field data collection (active learning), get documented consent from testers and restrict the export of the `hard_cases` folder.
- [ ] Decide whether the database needs encryption beyond file-based encryption (e.g. shared or managed devices).
