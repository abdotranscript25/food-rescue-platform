import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { CheckCircle2, Lock, ShieldCheck, ShieldAlert, Smartphone } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import OtpInput from '@/components/common/OtpInput';
import PageHeader from '@/components/common/PageHeader';
import { authApi } from '@/api/authApi';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';
import type { MfaSetupResponse } from '@/types/auth';

export default function MfaSecurityPage() {
  const queryClient = useQueryClient();

  const [setupData, setSetupData] = useState<MfaSetupResponse | null>(null);
  const [otpCode, setOtpCode] = useState('');

  // Statut réel de la MFA (partagé avec la vérification de session de l'application)
  const { data: me, isLoading: isLoadingStatus } = useQuery({
    queryKey: ['session'],
    queryFn: authApi.getCurrentUser,
    retry: false,
  });
  const mfaEnabled = Boolean(me?.mfaEnabled);
  const isActivating = setupData !== null;

  // Lancer le setup (générer le QR code)
  const setupMutation = useMutation({
    mutationFn: () => authApi.mfaSetup(),
    onSuccess: (data) => setSetupData(data),
    onError: (err: unknown) => toast.error(getErrorMessage(err, "Erreur lors de l'initialisation de la MFA.")),
  });

  // Vérifier le code et finaliser l'activation
  const verifyMutation = useMutation({
    mutationFn: (code: string) => authApi.mfaVerify({ code }),
    onSuccess: async () => {
      setSetupData(null);
      setOtpCode('');
      toast.success('Authentification à deux facteurs activée avec succès !');
      await queryClient.invalidateQueries({ queryKey: ['session'] });
    },
    onError: (err: unknown) => {
      setOtpCode('');
      toast.error(getErrorMessage(err, 'Code invalide. Réessayez.'));
    },
  });

  if (isLoadingStatus) {
    return (
      <div className="mx-auto max-w-3xl space-y-6">
        <Skeleton className="h-12 w-2/3 rounded-xl" />
        <Skeleton className="h-64 w-full rounded-3xl" />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-3xl space-y-8">
      <PageHeader
        title="Sécurité du compte"
        description="Protégez votre compte avec un code à usage unique généré par votre téléphone (Google Authenticator, Authy…)."
        actions={
          mfaEnabled ? (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-primary/12 px-3.5 py-1.5 text-sm font-semibold text-primary">
              <ShieldCheck className="size-4" /> MFA activée
            </span>
          ) : (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-citrus/15 px-3.5 py-1.5 text-sm font-semibold text-[oklch(0.5_0.13_55)] dark:text-citrus">
              <ShieldAlert className="size-4" /> MFA désactivée
            </span>
          )
        }
      />

      <section className="surface p-6 sm:p-8">
        {mfaEnabled ? (
          <div className="flex flex-col items-start gap-4 sm:flex-row">
            <span className="grid size-14 shrink-0 place-items-center rounded-2xl bg-primary/12 text-primary">
              <CheckCircle2 className="size-7" />
            </span>
            <div className="space-y-1.5">
              <h2 className="font-display text-xl font-semibold">Votre compte est protégé</h2>
              <p className="text-sm leading-relaxed text-muted-foreground">
                Un code à 6 chiffres vous est demandé à chaque connexion en plus de votre mot de passe. Après plusieurs codes
                erronés, la vérification est bloquée quelques minutes.
              </p>
            </div>
          </div>
        ) : !isActivating ? (
          <div className="space-y-5">
            <div className="space-y-1.5">
              <h2 className="font-display text-xl font-semibold">Activer la double authentification</h2>
              <p className="text-sm leading-relaxed text-muted-foreground">
                Même si quelqu'un découvre votre mot de passe, il ne pourra pas se connecter sans le code de votre téléphone.
              </p>
            </div>
            <Button onClick={() => setupMutation.mutate()} disabled={setupMutation.isPending} className="btn-brand h-11 rounded-full px-6 font-semibold">
              {setupMutation.isPending ? <LeafSpinner className="mr-2" /> : <Lock className="mr-2 size-4" />}
              Configurer la MFA
            </Button>
          </div>
        ) : (
          <div className="space-y-8 animate-in fade-in slide-in-from-bottom-2 duration-300">
            <ol className="flex items-center gap-3 text-sm font-medium">
              {['Scanner le QR code', 'Confirmer le code'].map((step, i) => (
                <li key={step} className="flex items-center gap-2">
                  <span className={cn('grid size-7 place-items-center rounded-full text-xs font-bold', i === 0 || otpCode.length > 0 ? 'bg-primary text-primary-foreground' : 'bg-muted text-muted-foreground')}>
                    {i + 1}
                  </span>
                  <span className="text-muted-foreground">{step}</span>
                  {i === 0 && <span className="mx-1 h-px w-8 bg-border" />}
                </li>
              ))}
            </ol>

            <div className="grid items-center gap-8 sm:grid-cols-[auto_1fr]">
              {setupData?.qrCodeImage && (
                <div className="mx-auto rounded-3xl border bg-white p-4 shadow-sm">
                  <img src={setupData.qrCodeImage} alt="QR Code MFA" className="size-48 object-contain" />
                </div>
              )}
              <div className="space-y-3">
                <p className="flex items-start gap-2 text-sm text-muted-foreground">
                  <Smartphone className="mt-0.5 size-4 shrink-0" />
                  Ouvrez votre application d'authentification et scannez l'image.
                </p>
                <p className="text-xs text-muted-foreground">
                  Impossible de scanner ? Saisissez ce code manuellement :{' '}
                  <code className="select-all rounded bg-muted px-2 py-1 font-mono text-foreground">{setupData?.secret}</code>
                </p>
              </div>
            </div>

            <div className="space-y-4 border-t pt-6">
              <p className="text-sm font-medium">Entrez le code affiché pour valider l'activation</p>
              <OtpInput value={otpCode} onChange={setOtpCode} disabled={verifyMutation.isPending} onComplete={(v) => verifyMutation.mutate(v)} />
              <div className="flex flex-wrap gap-3">
                <Button
                  onClick={() => verifyMutation.mutate(otpCode)}
                  disabled={verifyMutation.isPending || otpCode.length !== 6}
                  className="btn-brand h-11 rounded-full px-6 font-semibold"
                >
                  {verifyMutation.isPending && <LeafSpinner className="mr-2" />}
                  Activer
                </Button>
                <Button
                  variant="outline"
                  className="h-11 rounded-full"
                  onClick={() => {
                    setSetupData(null);
                    setOtpCode('');
                  }}
                >
                  Annuler
                </Button>
              </div>
            </div>
          </div>
        )}
      </section>
    </div>
  );
}
