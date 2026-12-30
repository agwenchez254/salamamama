"use client";

import { AnimatePresence, motion, useInView, useReducedMotion } from "framer-motion";
import { memo, useEffect, useRef, useState } from "react";

const PHASES = [
  { note: "Connection to KRA lost. Care and billing continue.", rows: ["Queued", "Queued", "Queued"] },
  { note: "Retrying automatically. Nothing is sent twice.", rows: ["Retrying", "Queued", "Queued"] },
  { note: "Connection restored. Sending in order.", rows: ["Fiscalized", "Retrying", "Queued"] },
  { note: "All invoices fiscalized.", rows: ["Fiscalized", "Fiscalized", "Fiscalized"] },
];
const INVOICES = ["INV-004817", "INV-004818", "INV-004819"];
const TONE: Record<string, string> = { Queued: "text-warn", Retrying: "text-urgent", Fiscalized: "text-ok" };

function BillingQueueBase() {
  const ref = useRef<HTMLDivElement>(null);
  const visible = useInView(ref, { amount: 0.4 });
  const reduce = useReducedMotion();
  const [i, setI] = useState(reduce ? 3 : 0);

  useEffect(() => {
    if (reduce || !visible) return;
    const t = setInterval(() => setI((n) => (n + 1) % PHASES.length), 2600);
    return () => clearInterval(t);
  }, [reduce, visible]);

  const phase = PHASES[i];
  return (
    <div ref={ref}>
      <div className="rounded-2xl border border-line bg-surface px-4 shadow-lift">
        {INVOICES.map((inv, n) => (
          <div key={inv} className="flex items-center justify-between border-t border-line py-3 text-sm first:border-t-0">
            <span className="font-mono text-[0.82rem]">{inv}</span>
            <AnimatePresence mode="wait" initial={false}>
              <motion.span
                key={phase.rows[n]}
                initial={{ opacity: 0, y: 4 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18 }}
                className={`text-xs font-semibold ${TONE[phase.rows[n]]}`}
              >
                {phase.rows[n]}
              </motion.span>
            </AnimatePresence>
          </div>
        ))}
      </div>
      <p className="mt-3 min-h-[2.5rem] px-1 text-sm text-muted" aria-live="polite">{phase.note}</p>
    </div>
  );
}

export const BillingQueue = memo(BillingQueueBase);
