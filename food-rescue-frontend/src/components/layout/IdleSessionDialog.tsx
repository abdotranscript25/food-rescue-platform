import { Timer } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';

interface IdleSessionDialogProps {
  open: boolean;
  secondsLeft: number;
  onStay: () => void;
  onLogout: () => void;
}

// Avertissement avant la déconnexion pour inactivité : ne se ferme pas en cliquant à côté, il faut répondre
export default function IdleSessionDialog({ open, secondsLeft, onStay, onLogout }: IdleSessionDialogProps) {
  return (
    <Dialog open={open} onOpenChange={() => undefined}>
      <DialogContent className="rounded-3xl sm:max-w-md" onInteractOutside={(e) => e.preventDefault()} onEscapeKeyDown={(e) => e.preventDefault()}>
        <DialogHeader>
          <span className="mb-2 grid size-12 place-items-center rounded-2xl bg-citrus/15 text-citrus">
            <Timer className="size-6" />
          </span>
          <DialogTitle className="font-display text-xl">Êtes-vous toujours là ?</DialogTitle>
          <DialogDescription>
            Sans activité de votre part, vous serez déconnecté dans <strong className="text-foreground">{secondsLeft} s</strong>, pour
            protéger votre compte.
          </DialogDescription>
        </DialogHeader>
        <DialogFooter className="gap-2 sm:gap-2">
          <Button variant="outline" className="rounded-full" onClick={onLogout}>
            Me déconnecter
          </Button>
          <Button className="btn-brand rounded-full" onClick={onStay} autoFocus>
            Rester connecté
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
