'use client';
import { Construction } from 'lucide-react';

export function EmptyState({ title, phase = 1 }: { title: string; phase?: number }) {
  return (
    <div className="flex flex-col items-center justify-center py-20 text-center">
      <div className="w-16 h-16 rounded-2xl bg-primary/10 flex items-center justify-center mb-4">
        <Construction size={28} className="text-primary" />
      </div>
      <h2 className="text-xl font-semibold text-foreground mb-2">{title}</h2>
      <p className="text-sm text-muted-foreground">Em breve — fase {phase}</p>
    </div>
  );
}
