import type { ProjectConfig } from '@/types/project';

export const PROJECT: ProjectConfig = {
  slug: 'plateScannerProject',
  name: 'plateScanner',
  badgeText: 'Offline Edge ALPR · CI Verified',
  domainKicker: 'COMPUTER VISION · ONNX QUANTIZATION · KOTLIN / PYTHON PARITY',
  headline: 'Offline Algerian licence plate recognition with sub-pixel Python-to-Kotlin parity.',
  summary:
    'End-to-end edge ALPR platform combining a 4-corner pose detector, OpenCV perspective rectification, an INT8-quantized Algerian OCR model trained on Colab T4 GPUs, multi-frame consensus voting, and a 7-module Android client requesting zero network permissions.',
  problemStatement:
    'Global ALPR models fail severely on Algerian 10- and 11-digit regional plates (baseline 35.5% OCR exact match, 0/62 on 11-digit plates) under perspective skew. Meanwhile, shipping neural pipelines to Android routinely introduces silent preprocessing drift between Python training and Kotlin inference.',
  solutionOverview:
    'A single source of truth (`shared-specs/`, schema v4.0) drives both the Python reference pipeline (`alpr_ml`) and the UI-free Kotlin Android SDK (`core-alpr-engine`, ONNX Runtime, OpenCV). Automated golden parity gates enforce exact cross-language agreement within 0.00012 px for corners and 5e-7 for OCR probabilities.',
  repoUrl: 'https://github.com/AimenSayoud/plateScannerProject',
  ciBadgeUrl: 'https://github.com/AimenSayoud/plateScannerProject/actions/workflows/ci.yml/badge.svg',
  ciRunUrl: 'https://github.com/AimenSayoud/plateScannerProject/actions',
  licenseLabel: 'MIT License (source code; see THIRD_PARTY_LICENSES.md)',
  hasCitation: true,
  heroMedia: {
    src: '/screenshots/dz-golden-sample.png',
    alt: 'plateScannerProject 4-corner pose detection and INT8 ONNX OCR on Algerian licence plate',
    caption: 'Offline edge ALPR: 4-corner pose warp & INT8 ONNX OCR (95.0% unseen exact match)',
    meta: 'Edge CV · ≤0.00012 px parity',
  },
  theme: {
    accentLight: '#b45309',
    accentDark: '#f59e0b',
    accentSoftLight: '#fef3c7',
    accentSoftDark: '#33220a',
    accentInkLight: '#ffffff',
    accentInkDark: '#1c1204',
    signalLight: '#047857',
    signalDark: '#34d399',
  },
  metrics: [
    { label: 'Unseen OCR Exact Match', value: '35.5% → 95.0%', note: '219 real crops (11-digit 60/62)' },
    { label: '4-Corner Plate Recall', value: '22% → 97.9%', note: '236 unseen LPA photos' },
    { label: 'Kotlin ↔ Python Parity', value: '≤ 0.00012 px', note: 'OCR prob Δ ≤ 5e-7 (24 scenes)' },
    { label: 'Network Permissions', value: '0 (100% Offline)', note: 'Checked on merged manifest' },
  ],
  pipelineCaption:
    'Identical 4-stage execution graph shared between Python (`alpr_ml`) and the 7-module Android engine (`core-alpr-engine`).',
  pipelineStages: [
    { step: '01', title: '4-Corner Pose', subtitle: 'ONNX Detector', detail: '2.8% mean corner error' },
    { step: '02', title: 'Rectification', subtitle: 'OpenCV Warp', detail: '192×64 canonical crop' },
    { step: '03', title: 'INT8 OCR', subtitle: 'Digits-Only DZ', detail: '95.0% exact match', accent: true },
    { step: '04', title: 'Consensus', subtitle: 'Schema v4 Rules', detail: 'Multi-frame voting' },
  ],
  modules: [
    { path: 'shared-specs/', role: 'Single source of truth: regional syntax rules v4, conformance vectors & 24 synthetic golden scenes', stack: 'JSON Schema · Python' },
    { path: 'ml-platform/alpr_ml/', role: 'Reference pipeline, geometry, corner refinement & synthetic Algerian plate/scene renderer', stack: 'Python · OpenCV · NumPy' },
    { path: 'ml-platform/model_compiler/', role: 'ONNX export, dynamic INT8 quantization, manifest SHA-256 checksums & parity gates', stack: 'ONNX Runtime · PyTorch' },
    { path: 'android-client/core-alpr-engine/', role: 'UI-free Kotlin SDK mirroring Python preprocessing, rectification, ONNX & consensus', stack: 'Kotlin · ORT · OpenCV' },
    { path: 'android-client/feature-* & app/', role: 'Jetpack Compose scanner, Room history, settings, Hilt DI & zero-network manifest guard', stack: 'Compose · CameraX · Room' },
  ],
  decisions: [
    {
      title: 'Transparent licensing & privacy governance',
      rationale:
        'Trained .onnx weights and raw third-party photos are intentionally withheld from the public repo pending LPA dataset licence confirmation and AGPL-3.0 detector review, while all source code, synthetic golden suites, tensor contracts, and evaluation JSONs are published openly.',
    },
    {
      title: 'Zero-network privacy enforced by build gate',
      rationale:
        'The Android build inspects the merged manifest to fail immediately if any transitive dependency injects INTERNET or ACCESS_NETWORK_STATE permissions—guaranteeing plate imagery never leaves the device.',
    },
    {
      title: 'Cross-language numerical parity over ad-hoc porting',
      rationale:
        'Instead of re-implementing preprocessing loosely on Android, both Python and Kotlin consume identical JSON contracts and synthetic golden images to lock corners within 0.00012 px and probabilities within 5e-7.',
    },
    {
      title: 'Dynamic INT8 OCR quantization',
      rationale:
        'Shrank the fine-tuned Algerian OCR model footprint by over 50% (3.07 MB → 1.02 MB) for fast mobile CPU execution without degrading exact-match accuracy.',
    },
  ],
  stack: ['Python 3.12', 'PyTorch', 'ONNX Runtime', 'OpenCV', 'INT8 Quantization', 'Kotlin', 'Jetpack Compose', 'CameraX', 'Hilt', 'Room', 'pytest', 'GitHub Actions'],
  quickstartCommands: [
    'git clone https://github.com/AimenSayoud/plateScannerProject.git',
    'cd plateScannerProject',
    'python shared-specs/validate_specs.py',
    'cd ml-platform && python -m pytest -q',
    'cd ../android-client && ./gradlew :core-alpr-engine:testDebugUnitTest',
  ],
  screenshots: [
    {
      src: '/screenshots/dz-golden-sample.png',
      title: 'Synthetic Golden Parity Scene (dz_00)',
      caption: 'Lossless synthetic Algerian plate scene generated by alpr_ml/synth to verify identical detector corners and OCR logits across Python and Kotlin.',
    },
  ],
  labTitle: 'Algerian Plate Schema v4 Validator & Benchmark Explorer',
  labSubtitle: 'Test real 10/11-digit plates and OCR homoglyph correction using the exact shared-specs v4.0 rules.',
};
