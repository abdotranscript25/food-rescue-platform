import { useState } from 'react';
import { toast } from 'sonner';
import { useQueryClient } from '@tanstack/react-query';
import { Image as ImageIcon } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import { productApi } from '@/api/productApi';
import type { ProductRequest } from '@/api/productApi';
import { getErrorMessage } from '@/lib/errors';
import { useAuthStore } from '@/store/authStore';

interface ProductFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

const emptyForm = (merchantId: string): ProductRequest => ({
  name: '',
  category: '',
  description: '',
  imageUrl: '',
  allergens: '',
  isPerishable: true,
  merchantId,
});

// Boîte de dialogue de création rapide d'un produit
export default function ProductFormDialog({ open, onOpenChange }: ProductFormDialogProps) {
  const queryClient = useQueryClient();
  const { id: userAuthId } = useAuthStore();

  // 💡 Récupération de l'UUID du marchand connecté en tant que String
  const merchantId = userAuthId ? String(userAuthId) : '';

  const [form, setForm] = useState<ProductRequest>(emptyForm(merchantId));
  const [isLoading, setIsLoading] = useState(false);
  const [previewError, setPreviewError] = useState(false);
  const [nameError, setNameError] = useState('');

  const close = (value: boolean) => {
    if (!value) {
      setForm(emptyForm(merchantId));
      setPreviewError(false);
      setNameError('');
    }
    onOpenChange(value);
  };

  const onSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!merchantId) {
      toast.error("Identifiant du marchand introuvable dans la session.");
      return;
    }
    if (form.name.trim().length < 2) {
      setNameError('Nom requis (min. 2 caractères)');
      return;
    }

    setIsLoading(true);
    try {
      await productApi.createProduct({ ...form, merchantId });
      toast.success(`Produit « ${form.name} » créé avec succès !`);
      await queryClient.invalidateQueries({ queryKey: ['products', merchantId] });
      close(false);
    } catch (error: unknown) {
      toast.error(getErrorMessage(error, 'Erreur lors de la création du produit.'));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={close}>
      <DialogContent className="max-h-[90vh] max-w-2xl overflow-y-auto rounded-3xl">
        <DialogHeader>
          <DialogTitle className="font-display text-2xl">Créer un nouveau produit</DialogTitle>
          <DialogDescription>Ajoutez un produit à votre catalogue pour pouvoir créer des offres ensuite.</DialogDescription>
        </DialogHeader>

        <form onSubmit={onSubmit} className="space-y-5" noValidate>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="pf-name">
                Nom du produit <span className="text-destructive">*</span>
              </Label>
              <Input id="pf-name" className="h-11 rounded-xl" placeholder="Ex : Pizza Margherita" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
              {nameError && <p className="text-xs text-destructive">{nameError}</p>}
            </div>
            <div className="space-y-2">
              <Label htmlFor="pf-category">Catégorie</Label>
              <Input id="pf-category" className="h-11 rounded-xl" placeholder="Ex : Pizza" value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} />
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor="pf-description">Description</Label>
            <textarea
              id="pf-description"
              rows={3}
              placeholder="Décrivez votre produit…"
              className="w-full rounded-xl border bg-card px-4 py-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="pf-image">URL de l'image</Label>
            <div className="relative">
              <ImageIcon className="absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
              <Input
                id="pf-image"
                className="h-11 rounded-xl pl-10"
                placeholder="https://images.unsplash.com/photo-…"
                value={form.imageUrl ?? ''}
                onChange={(e) => {
                  setForm({ ...form, imageUrl: e.target.value });
                  setPreviewError(false);
                }}
              />
            </div>
            {form.imageUrl && !previewError && (
              <img src={form.imageUrl} alt="Aperçu" className="mt-2 h-44 w-full rounded-2xl object-cover" onError={() => setPreviewError(true)} />
            )}
            {form.imageUrl && previewError && (
              <p className="rounded-xl bg-destructive/10 p-3 text-sm text-destructive">Impossible de charger l'image. Vérifiez l'URL.</p>
            )}
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor="pf-allergens">Allergènes</Label>
              <Input id="pf-allergens" className="h-11 rounded-xl" placeholder="Ex : gluten, lactose" value={form.allergens ?? ''} onChange={(e) => setForm({ ...form, allergens: e.target.value })} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="pf-perishable">Type de produit</Label>
              <select
                id="pf-perishable"
                className="h-11 w-full rounded-xl border bg-card px-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-primary/15"
                value={form.isPerishable ? 'true' : 'false'}
                onChange={(e) => setForm({ ...form, isPerishable: e.target.value === 'true' })}
              >
                <option value="true">Périssable (frais)</option>
                <option value="false">Non périssable</option>
              </select>
            </div>
          </div>

          <DialogFooter className="gap-2 sm:gap-2">
            <Button type="button" variant="outline" className="rounded-full" onClick={() => close(false)} disabled={isLoading}>
              Annuler
            </Button>
            <Button type="submit" className="btn-brand rounded-full px-6 font-semibold" disabled={isLoading}>
              {isLoading && <LeafSpinner className="mr-2" />}
              Créer le produit
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
