"use client";

import { AnimatePresence, LayoutGroup, motion, useInView, useReducedMotion } from "framer-motion";
import { memo, useEffect, useRef, useState } from "react";

type Row = { id: string; name: string; note: string; level: 1 | 2 | 3 | 4 | 5; status: string };

const LEVEL: Record<number, { label: string; cls: string }> = {
  1: { label: "Immediate", cls: "text-bad" },
  2: { label: "Very urgent", cls: "text-urgent" },
  3: { label: "Urgent", cls: "text-warn" },
  4: { label: "Standard", cls: "text-ok" },
  5: { label: "Awaiting triage", cls: "text-muted" },
};

const achieng: Row = { id: "a", name: "Achieng Odhiambo", note: "Postpartum day 3", level: 3, status: "Triaged" };
const halima: Row = { id: "h", name: "Halima Abdalla", note: "Antenatal visit", level: 4, status: "Triaged" };
const wanjiru = (level: 1 | 5, status: string): Row => ({ id: "w", name: "Wanjiru Kamau", note: "Antenatal, 34 weeks", level, status });

/** One scripted shift: a patient arrives, is triaged, jumps the queue, and is started. It explains the product; it is not live data. */
const SCENES: { rows: Row[]; toast?: string }[] = [
  { rows: [achieng, halima] },
  { rows: [achieng, halima, wanjiru(5, "Arrived")] },
  { rows: [wanjiru(1, "Triaged"), achieng, halima], toast: "Blood pressure alert raised" },
  { rows: [wanjiru(1, "In progress"), achieng, halima] },
];

function HeroQueueBase() {
  const ref = useRef<HTMLDivElement>(null);
  const visible = useInView(ref, { amount: 0.3 });
  const reduce = useReducedMotion();
  const [i, setI] = useState(reduce ? 3 : 0);

  useEffect(() => {
    if (reduce || !visible) return;
    const t = setInterval(() => setI((n) => (n + 1) % SCENES.length), 3600);
    return () => clearInterval(t);
  }, [reduce, visible]);

  const scene = SCENES[i];
  const spring = { type: "spring" as const, stiffness: 100, damping: 20 };

  return (
    <div ref={ref} className="relative" role="img" aria-label="Ward queue where a patient arrives, is triaged as immediate, and moves to the top">
      <div className="overflow-hidden rounded-3xl border border-line bg-surface shadow-lift">
        <div className="flex items-center justify-between border-b border-line bg-soft px-5 py-3">
          <span className="text-sm font-semibold">Ward queue</span>
          <span className="text-xs text-muted">Sample</span>
        </div>
        <LayoutGroup>
          <ul className="min-h-[11.5rem] px-5 py-1">
            <AnimatePresence initial={false} mode="popLayout">
              {scene.rows.map((r) => (
                <motion.li
                  key={r.id}
                  layout
                  initial={{ opacity: 0, y: -8 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0 }}
                  transition={spring}
                  className="flex items-center gap-3 border-t border-line py-3 first:border-t-0"
                >
                  <span className="grid size-9 shrink-0 place-items-center rounded-full bg-coral-soft text-xs font-semibold" aria-hidden="true">
                    {r.name.split(" ").map((p) => p[0]).join("")}
                  </span>
                  <span className="min-w-0 grow">
                    <span className="block truncate text-sm font-medium">{r.name}</span>
                    <span className="block truncate text-xs text-muted">{r.note}, {r.status.toLowerCase()}</span>
                  </span>
                  <span className={`inline-flex shrink-0 items-center gap-1.5 text-xs font-semibold ${LEVEL[r.level].cls}`}>
                    <span className="size-1.5 rounded-full bg-current" />{LEVEL[r.level].label}
                  </span>
                </motion.li>
              ))}
            </AnimatePresence>
          </ul>
        </LayoutGroup>
      </div>

      <AnimatePresence>
        {scene.toast && (
          <motion.div
            key="toast"
            role="status"
            initial={{ opacity: 0, y: 10, scale: 0.96 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 6 }}
            transition={{ type: "spring", stiffness: 260, damping: 18 }}
            className="absolute -top-4 right-4 rounded-full bg-coral px-4 py-2 text-xs font-semibold text-[oklch(0.22_0.02_250)] shadow-lift"
          >
            {scene.toast}
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}

export const HeroQueue = memo(HeroQueueBase);
