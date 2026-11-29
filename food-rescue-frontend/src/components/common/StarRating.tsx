import { useState } from 'react';
import { Star } from 'lucide-react';
import { cn } from '@/lib/utils';

interface StarRatingProps {
  value: number;
  onChange?: (value: number) => void; // si absent : affichage seul
  size?: 'sm' | 'md' | 'lg';
  className?: string;
}

const SIZES = { sm: 'size-3.5', md: 'size-5', lg: 'size-7' };

export default function StarRating({ value, onChange, size = 'md', className }: StarRatingProps) {
  const [hover, setHover] = useState(0);
  const active = hover || value;
  const interactive = Boolean(onChange);

  return (
    <div className={cn('inline-flex items-center gap-0.5', className)} role={interactive ? 'radiogroup' : 'img'} aria-label={`Note : ${value} sur 5`}>
      {[1, 2, 3, 4, 5].map((star) => {
        const filled = star <= Math.round(active);
        const icon = (
          <Star className={cn(SIZES[size], 'transition-colors', filled ? 'fill-citrus text-citrus' : 'text-muted-foreground/30')} />
        );
        return interactive ? (
          <button
            key={star}
            type="button"
            role="radio"
            aria-checked={star === value}
            aria-label={`${star} étoile${star > 1 ? 's' : ''}`}
            onClick={() => onChange?.(star)}
            onMouseEnter={() => setHover(star)}
            onMouseLeave={() => setHover(0)}
            className="rounded p-0.5 transition-transform hover:scale-110"
          >
            {icon}
          </button>
        ) : (
          <span key={star}>{icon}</span>
        );
      })}
    </div>
  );
}
