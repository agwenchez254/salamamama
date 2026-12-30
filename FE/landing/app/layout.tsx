import type { Metadata } from "next";
import { GeistMono } from "geist/font/mono";
import { GeistSans } from "geist/font/sans";
import "./globals.css";

export const metadata: Metadata = {
  title: "UzimaLedger | Hospital management for Kenyan facilities",
  description:
    "Maternal care, billing with KRA eTIMS, and optional HR and payroll in one audited hospital system. Modules switch on per facility.",
};

/** Runs before first paint so the saved choice (or the system setting) never flashes the wrong theme. */
const THEME_SCRIPT = `(function(){try{var s=localStorage.getItem('ul-theme');var t=s||(matchMedia('(prefers-color-scheme: dark)').matches?'dark':'light');document.documentElement.dataset.theme=t;}catch(e){}})();`;

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className={`${GeistSans.variable} ${GeistMono.variable}`} suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: THEME_SCRIPT }} />
      </head>
      {/* Extensions such as ColorZilla add attributes to <body> before React hydrates. */}
      <body suppressHydrationWarning>{children}</body>
    </html>
  );
}
