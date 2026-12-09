import { useRef, useState } from 'react';
import type { DragEvent } from 'react';
import { ImagePlus, Link2, Trash2, UploadCloud } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { LeafSpinner } from '@/components/brand/BrandLoader';
import { imageApi } from '@/api/imageApi';
import { getErrorMessage } from '@/lib/errors';
import { resolveImageUrl } from '@/lib/format';
import { ALLOWED_IMAGE_TYPES, checkImageFile } from '@/lib/validation';
import { cn } from '@/lib/utils';

interface ImageUploadFieldProps {
  value: string;
  onChange: (url: string) => void;
  error?: string | null;
}

// Image d'un produit : envoi d'un fichier depuis l'appareil (contrôlé côté navigateur ET côté serveur) ou adresse https://
export default function ImageUploadField({ value, onChange, error }: ImageUploadFieldProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [progress, setProgress] = useState<number | null>(null);
  const [localError, setLocalError] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [showUrl, setShowUrl] = useState(false);
  const [previewFailed, setPreviewFailed] = useState(false);

  const uploading = progress !== null;
  const preview = resolveImageUrl(value);
  const message = localError ?? error ?? null;

  const handleFile = async (file: File | undefined) => {
    if (!file) return;
    const problem = checkImageFile(file);
    if (problem) {
      setLocalError(problem);
      return;
    }
    setLocalError(null);
    setPreviewFailed(false);
    setProgress(0);
    try {
      const url = await imageApi.uploadProductImage(file, setProgress);
      onChange(url);
    } catch (err: unknown) {
      setLocalError(getErrorMessage(err, "L'envoi de l'image a échoué."));
    } finally {
      setProgress(null);
      if (inputRef.current) inputRef.current.value = '';
    }
  };

  const onDrop = (event: DragEvent<HTMLDivElement>) => {
    event.preventDefault();
    setDragging(false);
    void handleFile(event.dataTransfer.files?.[0]);
  };

  return (
    <div className="space-y-3">
      <div
        onDragOver={(e) => {
          e.preventDefault();
          setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={onDrop}
        className={cn(
          'relative overflow-hidden rounded-2xl border-2 border-dashed p-4 transition-colors',
          dragging ? 'border-primary bg-primary/8' : 'border-input bg-muted/40',
          message && 'border-destructive/50'
        )}
      >
        {preview && !previewFailed ? (
          <div className="flex items-center gap-4">
            <img src={preview} alt="Aperçu du produit" className="h-24 w-32 shrink-0 rounded-xl object-cover" onError={() => setPreviewFailed(true)} />
            <div className="min-w-0 flex-1 space-y-2">
              <p className="truncate text-xs text-muted-foreground">{value}</p>
              <div className="flex flex-wrap gap-2">
                <Button type="button" size="sm" variant="outline" className="rounded-full" onClick={() => inputRef.current?.click()} disabled={uploading}>
                  <ImagePlus className="mr-1.5 size-3.5" />
                  Remplacer
                </Button>
                <Button type="button" size="sm" variant="ghost" className="rounded-full text-destructive hover:bg-destructive/10 hover:text-destructive" onClick={() => onChange('')} disabled={uploading}>
                  <Trash2 className="mr-1.5 size-3.5" />
                  Retirer
                </Button>
              </div>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => inputRef.current?.click()}
            disabled={uploading}
            className="flex w-full flex-col items-center gap-2 py-4 text-center text-sm text-muted-foreground transition hover:text-foreground"
          >
            {uploading ? <LeafSpinner className="size-6 text-primary" /> : <UploadCloud className="size-7 text-primary" />}
            <span className="font-medium text-foreground">{uploading ? `Envoi en cours… ${progress}%` : 'Cliquez ou glissez une image ici'}</span>
            <span className="text-xs">JPG ou PNG, 2 Mo maximum</span>
          </button>
        )}

        {uploading && (
          <div className="absolute inset-x-0 bottom-0 h-1 bg-primary/15">
            <div className="h-full bg-primary transition-[width]" style={{ width: `${progress}%` }} />
          </div>
        )}

        <input ref={inputRef} type="file" accept={ALLOWED_IMAGE_TYPES.join(',')} className="sr-only" onChange={(e) => void handleFile(e.target.files?.[0])} />
      </div>

      {message && (
        <p role="alert" className="text-xs text-destructive">
          {message}
        </p>
      )}

      <button type="button" onClick={() => setShowUrl((v) => !v)} className="flex items-center gap-1.5 text-xs font-medium text-primary hover:underline">
        <Link2 className="size-3.5" />
        {showUrl ? "Masquer l'adresse" : 'Ou utiliser une adresse https://'}
      </button>
      {showUrl && (
        <Input
          value={value}
          onChange={(e) => {
            setLocalError(null);
            setPreviewFailed(false);
            onChange(e.target.value);
          }}
          maxLength={500}
          placeholder="https://images.unsplash.com/…"
          className="h-11 rounded-xl"
          aria-label="Adresse de l'image"
        />
      )}
    </div>
  );
}
