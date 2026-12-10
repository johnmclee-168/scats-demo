// Operating-mode badge: shape glyph + text label + colour, never colour alone (WCAG 1.4.1).
import { MODE_STYLES, type Mode } from '../model';

export function ModeBadge({ mode }: { mode: Mode }) {
  const style = MODE_STYLES[mode];
  return (
    <span className="mode-badge" style={{ color: style.color, borderColor: style.color }} title={style.description}>
      <span aria-hidden="true">{style.glyph}</span> {style.label}
    </span>
  );
}

export function Legend() {
  return (
    <ul className="legend" aria-label="Legend: operating modes">
      {Object.entries(MODE_STYLES).map(([mode, s]) => (
        <li key={mode}>
          <ModeBadge mode={mode as Mode} /> <span className="legend-desc">{s.description}</span>
        </li>
      ))}
    </ul>
  );
}
