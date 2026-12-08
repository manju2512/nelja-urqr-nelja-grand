import type { Metadata } from 'next';
import './globals.css';
import { QueryProvider } from '../providers/QueryProvider';
import { BridgeSyncProvider } from '../providers/BridgeSyncProvider';

export const metadata: Metadata = {
  title: 'Nelja Grand — Powered by Nelja UrQr',
  description: 'Nelja Grand Fine Dining — Powered by Nelja UrQr - Dine-in, Takeaway & Table Ordering',
  manifest: '/manifest.json',
  appleWebApp: {
    capable: true,
    statusBarStyle: 'black-translucent',
    title: 'Nelja Grand',
  },
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body>
        <QueryProvider>
          
            {/* BridgeSyncProvider activates Supabase Realtime CDC for the shared bridge */}
            <BridgeSyncProvider>
              {children}
            </BridgeSyncProvider>
          
        </QueryProvider>
      </body>
    </html>
  );
}
