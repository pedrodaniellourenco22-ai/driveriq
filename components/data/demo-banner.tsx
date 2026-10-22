'use client';
import { AlertTriangle } from 'lucide-react';

export function DemoBanner() {
  return (
    <div className="w-full bg-amber-500/10 border-b border-amber-500/30 px-4 py-2 flex items-center justify-center gap-2 text-amber-400 text-sm font-medium">
      <AlertTriangle size={16} />
      <span>DEMO — Estes dados são fictícios e servem apenas de exemplo.</span>
    </div>
  );
}
