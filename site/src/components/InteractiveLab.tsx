'use client';

import { useMemo, useState } from 'react';
import { CheckCircle2, ShieldAlert, Sparkles } from 'lucide-react';

const HOMOGLYPH_TO_DIGIT: Record<string, string> = {
  O: '0',
  D: '0',
  Q: '0',
  I: '1',
  L: '1',
  Z: '2',
  S: '5',
  G: '6',
  B: '8',
};

const VEHICLE_CLASSES: Record<string, string> = {
  '1': 'Passenger car',
  '2': 'Truck / Heavy goods',
  '3': 'Light commercial van',
  '4': 'Bus / Coach',
  '5': 'Road tractor',
  '6': 'Other motor vehicle',
  '7': 'Special equipment',
  '8': 'Trailer / Semi-trailer',
  '9': 'Motorcycle',
};

const WILAYA_SAMPLE: Record<number, string> = {
  1: 'Adrar',
  5: 'Batna',
  6: 'Béjaïa',
  9: 'Blida',
  15: 'Tizi Ouzou',
  16: 'Algiers',
  19: 'Sétif',
  25: 'Constantine',
  31: 'Oran',
  35: 'Boumerdès',
  42: 'Tipaza',
  58: 'El Meniaa',
};

const PRESETS = [
  { label: 'Algiers 10-digit', value: '12345 118 16', plateStyle: 'rear' as const },
  { label: 'Blida 11-digit serial', value: '074597 119 09', plateStyle: 'front' as const },
  { label: 'Noisy OCR (O/I/B)', value: 'O74597 I1B 31', plateStyle: 'rear' as const },
  { label: 'Invalid Wilaya (99)', value: '12345 118 99', plateStyle: 'front' as const },
];

export function InteractiveLab() {
  const [rawInput, setRawInput] = useState('074597 119 16');
  const [plateSide, setPlateSide] = useState<'rear' | 'front'>('rear');

  const analysis = useMemo(() => {
    const cleaned = rawInput.toUpperCase().replace(/[^A-Z0-9]/g, '');
    const fixes: string[] = [];
    let normalized = '';

    for (const ch of cleaned) {
      if (HOMOGLYPH_TO_DIGIT[ch]) {
        fixes.push(`${ch}→${HOMOGLYPH_TO_DIGIT[ch]}`);
        normalized += HOMOGLYPH_TO_DIGIT[ch];
      } else {
        normalized += ch;
      }
    }

    const digitsOnly = /^[0-9]+$/.test(normalized);
    const validLen = normalized.length === 10 || normalized.length === 11;

    if (!digitsOnly || !validLen) {
      return {
        valid: false,
        normalized,
        fixes,
        reason: !digitsOnly
          ? 'Contains non-digit characters outside the Algerian digit alphabet.'
          : `Expected 10 or 11 digits (got ${normalized.length}).`,
      };
    }

    const serial = normalized.slice(0, normalized.length - 5);
    const vehicleClass = normalized.slice(-5, -4);
    const year = normalized.slice(-4, -2);
    const wilayaNum = Number.parseInt(normalized.slice(-2), 10);

    const classOk = vehicleClass >= '1' && vehicleClass <= '9';
    const wilayaOk = wilayaNum >= 1 && wilayaNum <= 69;

    if (!classOk) {
      return {
        valid: false,
        normalized,
        fixes,
        reason: `Vehicle class digit "${vehicleClass}" must be 1–9 (schema v4 numeric_slices).`,
      };
    }

    if (!wilayaOk) {
      return {
        valid: false,
        normalized,
        fixes,
        reason: `Wilaya code "${normalized.slice(-2)}" is outside 01–69 (58 current + 11 upcoming).`,
      };
    }

    const wilayaLabel =
      WILAYA_SAMPLE[wilayaNum] ?? (wilayaNum <= 58 ? `Wilaya #${wilayaNum}` : `New 2027 Wilaya #${wilayaNum}`);

    return {
      valid: true,
      normalized,
      fixes,
      serial,
      vehicleClass,
      vehicleClassLabel: VEHICLE_CLASSES[vehicleClass] ?? 'Registered class',
      year,
      wilayaCode: normalized.slice(-2),
      wilayaLabel,
      formatted: `${serial}  ${vehicleClass}${year}  ${normalized.slice(-2)}`,
    };
  }, [rawInput]);

  return (
    <div className="lab-card">
      <div className="lab-tabs" role="group" aria-label="Sample Algerian licence plates">
        {PRESETS.map((p) => (
          <button
            key={p.label}
            type="button"
            className={`lab-tab ${rawInput === p.value ? 'active' : ''}`}
            onClick={() => {
              setRawInput(p.value);
              setPlateSide(p.plateStyle);
            }}
          >
            {p.label}
          </button>
        ))}
        <button
          type="button"
          className="lab-tab"
          onClick={() => setPlateSide((s) => (s === 'rear' ? 'front' : 'rear'))}
        >
          Plate Color: {plateSide === 'rear' ? 'Yellow (Rear)' : 'White (Front)'}
        </button>
      </div>

      <div className="lab-grid">
        <div className="lab-panel">
          <label
            htmlFor="plate-input"
            style={{ display: 'block', fontSize: '0.76rem', fontFamily: 'var(--font-mono)', color: 'var(--ink-muted)', marginBottom: '0.45rem' }}
          >
            RAW OCR CANDIDATE STRING (TRY LETTERS LIKE O, I, B, S):
          </label>
          <input
            id="plate-input"
            type="text"
            value={rawInput}
            onChange={(e) => setRawInput(e.target.value)}
            maxLength={18}
            style={{
              width: '100%',
              padding: '0.68rem 0.85rem',
              borderRadius: '6px',
              border: '1px solid var(--border-strong)',
              background: 'var(--surface)',
              color: 'var(--ink)',
              fontFamily: 'var(--font-mono)',
              fontSize: '1rem',
              letterSpacing: '0.08em',
            }}
          />

          {/* Simulated Algerian Plate Rendering */}
          <div
            style={{
              marginTop: '1rem',
              padding: '0.85rem 1.1rem',
              borderRadius: '8px',
              border: '3px solid #18181b',
              background: plateSide === 'rear' ? '#facc15' : '#f8fafc',
              color: '#09090b',
              fontFamily: 'var(--font-mono)',
              fontSize: 'clamp(1.3rem, 3vw, 1.85rem)',
              fontWeight: 700,
              letterSpacing: '0.14em',
              textAlign: 'center',
              boxShadow: 'inset 0 0 0 2px rgba(0,0,0,0.08)',
            }}
            aria-live="polite"
          >
            {analysis.valid ? analysis.formatted : analysis.normalized || '—'}
          </div>

          <div
            style={{
              marginTop: '0.85rem',
              display: 'flex',
              alignItems: 'center',
              gap: '0.5rem',
              fontSize: '0.86rem',
              color: analysis.valid ? 'var(--signal)' : '#dc2626',
              fontWeight: 600,
            }}
          >
            {analysis.valid ? (
              <>
                <CheckCircle2 size={16} aria-hidden="true" />
                Valid Algerian Plate (Schema v4.0 · DZ)
              </>
            ) : (
              <>
                <ShieldAlert size={16} aria-hidden="true" />
                {analysis.reason}
              </>
            )}
          </div>

          {analysis.fixes.length > 0 && (
            <p style={{ margin: '0.5rem 0 0', fontSize: '0.8rem', fontFamily: 'var(--font-mono)', color: 'var(--accent)' }}>
              <Sparkles size={13} style={{ display: 'inline', verticalAlign: '-2px', marginRight: '4px' }} />
              Homoglyphs auto-corrected: {analysis.fixes.join(', ')}
            </p>
          )}

          {analysis.valid && (
            <div className="lab-kv-grid">
              <div className="lab-kv">
                <span>Serial ({analysis.serial?.length} digits)</span>
                <strong>{analysis.serial}</strong>
              </div>
              <div className="lab-kv">
                <span>Class ({analysis.vehicleClass})</span>
                <strong>{analysis.vehicleClassLabel}</strong>
              </div>
              <div className="lab-kv">
                <span>Model Year</span>
                <strong>20{analysis.year}</strong>
              </div>
              <div className="lab-kv">
                <span>Wilaya ({analysis.wilayaCode})</span>
                <strong>{analysis.wilayaLabel}</strong>
              </div>
            </div>
          )}
        </div>

        {/* Verified Before/After Benchmark Bars */}
        <div className="lab-panel">
          <p className="eyebrow" style={{ marginBottom: '0.85rem' }}>
            VERIFIED HELD-OUT PROGRESSION
          </p>
          {[
            { label: 'OCR Exact Match (219 unseen crops)', before: 35.5, after: 95.0, unit: '%' },
            { label: '4-Corner Plate Recall (236 LPA photos)', before: 22.0, after: 97.9, unit: '%' },
            { label: '11-Digit Plate OCR Exact (62 unseen)', before: 0.0, after: 96.8, unit: '%' },
          ].map((row) => (
            <div key={row.label} style={{ marginBottom: '1rem' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.8rem', marginBottom: '0.3rem' }}>
                <span style={{ color: 'var(--ink)' }}>{row.label}</span>
                <span style={{ fontFamily: 'var(--font-mono)', color: 'var(--accent)', fontWeight: 600 }}>
                  {row.before}
                  {row.unit} → {row.after}
                  {row.unit}
                </span>
              </div>
              <div style={{ height: '9px', borderRadius: '999px', background: 'var(--surface-quiet)', overflow: 'hidden', position: 'relative' }}>
                <div
                  style={{
                    width: `${row.after}%`,
                    height: '100%',
                    background: 'var(--accent)',
                    borderRadius: '999px',
                  }}
                />
                <div
                  style={{
                    position: 'absolute',
                    left: 0,
                    top: 0,
                    width: `${row.before}%`,
                    height: '100%',
                    background: 'var(--ink-muted)',
                    opacity: 0.45,
                  }}
                />
              </div>
            </div>
          ))}
          <p className="muted-copy" style={{ fontSize: '0.8rem', marginTop: '0.6rem' }}>
            Grey bar: baseline global model before this work. Highlight bar: fine-tuned Algerian pose + INT8 OCR pipeline. Mean corner error dropped from <strong>7.3% → 2.8%</strong> of plate width.
          </p>
        </div>
      </div>
    </div>
  );
}
