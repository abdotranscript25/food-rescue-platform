import { cn } from '@/lib/utils';

function score(password: string): number {
  let s = 0;
  if (password.length >= 6) s++;
  if (password.length >= 10) s++;
  if (/[A-Z]/.test(password) && /[a-z]/.test(password)) s++;
  if (/\d/.test(password) && /[^A-Za-z0-9]/.test(password)) s++;
  return s;
}

const LABELS = ['Trop court', 'Faible', 'Correct', 'Solide', 'Excellent'];

export default function PasswordStrength({ password }: { password: string }) {
  if (!password) return null;
  const s = password.length < 6 ? 0 : score(password);
  const colors = ['bg-destructive', 'bg-destructive', 'bg-citrus', 'bg-primary', 'bg-primary'];

  return (
    <div className="space-y-1.5" aria-live="polite">
      <div className="flex gap-1.5">
        {[0, 1, 2, 3].map((i) => (
          <span key={i} className={cn('h-1.5 flex-1 rounded-full bg-muted transition-colors', i < s && colors[s])} />
        ))}
      </div>
      <p className="text-xs text-muted-foreground">Robustesse : {LABELS[s]}. Mélangez majuscules, chiffres et symboles.</p>
    </div>
  );
}
