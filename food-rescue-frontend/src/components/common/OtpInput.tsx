import { useRef } from 'react';
import type { ClipboardEvent, KeyboardEvent } from 'react';
import { cn } from '@/lib/utils';

interface OtpInputProps {
  value: string;
  onChange: (value: string) => void;
  length?: number;
  disabled?: boolean;
  autoFocus?: boolean;
  onComplete?: (value: string) => void;
}

// Saisie d'un code à usage unique : une case par chiffre, collage et navigation au clavier gérés
export default function OtpInput({ value, onChange, length = 6, disabled, autoFocus, onComplete }: OtpInputProps) {
  const refs = useRef<Array<HTMLInputElement | null>>([]);

  const commit = (next: string, focusIndex: number) => {
    const clean = next.replace(/\D/g, '').slice(0, length);
    onChange(clean);
    refs.current[Math.min(focusIndex, length - 1)]?.focus();
    if (clean.length === length) onComplete?.(clean);
  };

  const handleChange = (index: number, raw: string) => {
    const digit = raw.replace(/\D/g, '').slice(-1);
    if (!digit) return;
    const chars = value.split('');
    chars[Math.min(index, chars.length)] = digit;
    commit(chars.join(''), index + 1);
  };

  const handleKeyDown = (index: number, event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Backspace') {
      event.preventDefault();
      const chars = value.split('');
      if (chars[index] !== undefined) {
        chars.splice(index, 1);
        onChange(chars.join(''));
      } else if (index > 0) {
        chars.splice(index - 1, 1);
        onChange(chars.join(''));
        refs.current[index - 1]?.focus();
      }
    } else if (event.key === 'ArrowLeft' && index > 0) {
      refs.current[index - 1]?.focus();
    } else if (event.key === 'ArrowRight' && index < length - 1) {
      refs.current[index + 1]?.focus();
    }
  };

  const handlePaste = (event: ClipboardEvent<HTMLInputElement>) => {
    event.preventDefault();
    const pasted = event.clipboardData.getData('text');
    commit(pasted, pasted.replace(/\D/g, '').length);
  };

  return (
    <div className="flex justify-center gap-2 sm:gap-3">
      {Array.from({ length }, (_, i) => (
        <input
          key={i}
          ref={(el) => {
            refs.current[i] = el;
          }}
          value={value[i] ?? ''}
          onChange={(e) => handleChange(i, e.target.value)}
          onKeyDown={(e) => handleKeyDown(i, e)}
          onPaste={handlePaste}
          onFocus={(e) => e.target.select()}
          disabled={disabled}
          autoFocus={autoFocus && i === 0}
          inputMode="numeric"
          autoComplete={i === 0 ? 'one-time-code' : 'off'}
          maxLength={1}
          aria-label={`Chiffre ${i + 1}`}
          className={cn(
            'size-12 rounded-xl border-2 bg-card text-center font-display text-2xl font-bold outline-none transition sm:size-14',
            'focus:border-primary focus:ring-4 focus:ring-primary/20 disabled:opacity-60',
            value[i] ? 'border-primary/60' : 'border-input'
          )}
        />
      ))}
    </div>
  );
}
