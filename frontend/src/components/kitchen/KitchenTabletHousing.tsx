'use client';

import React from 'react';
import { Wifi, Flame, AlertCircle } from 'lucide-react';
import { useKitchenStore } from '../../store/useKitchenStore';

interface KitchenTabletHousingProps {
  children: React.ReactNode;
  screenNumber: number;
  screenTitle: string;
  className?: string;
}

export const KitchenTabletHousing: React.FC<KitchenTabletHousingProps> = ({
  children,
  screenNumber,
  screenTitle,
  className = '',
}) => {
  const { waiterAlertNotice, dismissWaiterAlert } = useKitchenStore();

  return (
    <div className="flex flex-col items-center w-full max-w-[1080px] shrink-0">
      <div className="mb-2.5 flex items-center gap-2 rounded-full border border-[#EFE6DA] bg-white/90 px-3.5 py-1 text-xs font-bold tracking-wider text-slate-700 shadow-sm backdrop-blur">
        <span className="flex h-2 w-2 rounded-full bg-[#E8722E] animate-pulse" />
        <span className="font-mono text-[11px] text-[#E8722E] font-extrabold">
          KDS SCREEN {screenNumber}
        </span>
        <span className="text-slate-300">•</span>
        <span className="text-slate-800 font-semibold">{screenTitle}</span>
      </div>

      <div
        className={`relative flex flex-col w-full h-[700px] bg-slate-900 border-[10px] border-slate-800 rounded-[28px] shadow-2xl overflow-hidden ${className}`}
      >
        {/* Tablet Top Camera & Sensor Bar */}
        <div className="h-4 bg-slate-800 flex items-center justify-center gap-2 px-4 select-none">
          <div className="h-1.5 w-1.5 rounded-full bg-slate-700 border border-slate-600" />
          <div className="h-1 w-4 rounded-full bg-slate-700" />
        </div>

        <header className="h-12 bg-white border-b border-[#EFE6DA] px-5 flex items-center justify-between text-xs font-bold select-none shrink-0 z-30">
          <div className="flex items-center gap-3">
            <div className="flex items-center gap-1.5 text-[#E8722E] font-black font-mono">
              <Flame className="h-4 w-4 text-[#E8722E] fill-[#E8722E]" />
              <span>NELJA GRAND KDS • Nelja — UrQr</span>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="flex items-center gap-1 text-emerald-600 font-mono text-[10px] font-bold">
              <Wifi className="h-3.5 w-3.5" />
              <span>ONLINE</span>
            </div>
          </div>
        </header>

        {/* Waiter Alert Notification Toast */}
        {waiterAlertNotice && (
          <div className="bg-amber-50 text-amber-900 text-xs font-bold px-4 py-2 flex items-center justify-between z-30 border-b border-slate-700">
            <div className="flex items-center gap-2">
              <AlertCircle className="h-3.5 w-3.5 text-amber-400 shrink-0" />
              <span>{waiterAlertNotice}</span>
            </div>
            <button
              onClick={dismissWaiterAlert}
              className="text-[10px] text-slate-400 hover:text-white underline ml-2"
            >
              Dismiss
            </button>
          </div>
        )}

        {/* Canvas Interior */}
        <div className="flex-1 bg-[#FAF6EE] text-slate-900 flex flex-col overflow-hidden relative">
          {children}
        </div>
      </div>
    </div>
  );
};