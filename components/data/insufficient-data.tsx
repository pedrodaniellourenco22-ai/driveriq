'use client';
import { Info } from 'lucide-react';
import { ptPT } from '@/i18n/pt-PT';

export function InsufficientData() {
  return (
    <div className="flex items-center gap-3 p-4 rounded-xl bg-muted/50 border border-border text-muted-foreground">
      <Info size={20} className="shrink-0" />
      <p className="text-sm">{ptPT.common.dadosInsuficientes}</p>
    </div>
  );
}
