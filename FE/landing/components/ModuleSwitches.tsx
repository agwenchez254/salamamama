"use client";

import { AnimatePresence, LayoutGroup, motion } from "framer-motion";
import { useState } from "react";

type Key = "maternal" | "etims" | "hr";

/** Colour per module matches the rest of the page: coral clinical, sky billing, sun payroll. */
const MODULES: { key: Key; title: string; note: string; chip: string }[] = [
  { key: "maternal", title: "SalamaMama maternal care", note: "Antenatal, delivery and postpartum", chip: "bg-coral" },
  { key: "etims", title: "eTIMS and SHA connector", note: "KRA fiscalization and claims", chip: "bg-sky" },
  { key: "hr", title: "HR and Payroll", note: "Employees, payroll, payslips", chip: "bg-sun" },
];

const MENU: { label: string; needs: Key | null; chip: string }[] = [
  { label: "Patients", needs: null, chip: "bg-accent" },
  { label: "Ward queue", needs: null, chip: "bg-accent" },
  { label: "Invoices", needs: null, chip: "bg-accent" },
  { label: "Mothers", needs: "maternal", chip: "bg-coral" },
  { label: "Escalations", needs: "maternal", chip: "bg-coral" },
  { label: "eTIMS queue", needs: "etims", chip: "bg-sky" },
  { label: "Employees", needs: "hr", chip: "bg-sun" },
  { label: "Payroll", needs: "hr", chip: "bg-sun" },
];

/** Clickable: flipping a module shows exactly what appears in the menu for that facility. */
export function ModuleSwitches() {
  const [on, setOn] = useState<Record<Key, boolean>>({ maternal: true, etims: true, hr: false });
  const visible = MENU.filter((m) => m.needs === null || on[m.needs]);

  return (
    <div className="grid items-stretch gap-5 md:grid-cols-[1.2fr_1fr]">
      <ul className="panel shadow-lift">
        {MODULES.map((m, idx) => (
          <li key={m.key} className={`flex items-center gap-4 p-5 ${idx ? "border-t border-line" : ""}`}>
            <span className={`size-10 shrink-0 shape-leaf ${m.chip}`} aria-hidden="true" />
            <div className="grow">
              <p className="font-medium">{m.title}</p>
              <p className="text-sm text-muted">{m.note}</p>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={on[m.key]}
              aria-label={`${m.title} ${on[m.key] ? "on" : "off"}`}
              onClick={() => setOn((s) => ({ ...s, [m.key]: !s[m.key] }))}
              className={`relative h-7 w-12 shrink-0 rounded-full transition-colors duration-300 ${on[m.key] ? "bg-accent" : "bg-ink/25"}`}
            >
              <motion.span
                className="absolute left-0.5 top-0.5 size-6 rounded-full bg-surface shadow"
                animate={{ x: on[m.key] ? 20 : 0 }}
                transition={{ type: "spring", stiffness: 500, damping: 30 }}
              />
            </button>
          </li>
        ))}
        <li className="border-t border-line px-5 py-3 text-xs text-muted">Core HMS is always included.</li>
      </ul>

      <div className="rounded-3xl bg-deep p-5 text-deep-ink" aria-live="polite">
        <p className="mb-3 text-sm font-medium text-deep-muted">What your staff see</p>
        <LayoutGroup>
          <ul className="space-y-1.5">
            <AnimatePresence initial={false} mode="popLayout">
              {visible.map((m) => (
                <motion.li
                  key={m.label}
                  layout
                  initial={{ opacity: 0, x: -8 }}
                  animate={{ opacity: 1, x: 0 }}
                  exit={{ opacity: 0, x: 8 }}
                  transition={{ type: "spring", stiffness: 140, damping: 20 }}
                  className="flex items-center gap-3 rounded-full bg-white/10 px-4 py-2 text-sm"
                >
                  <span className={`size-2.5 rounded-sm ${m.chip}`} aria-hidden="true" />{m.label}
                </motion.li>
              ))}
            </AnimatePresence>
          </ul>
        </LayoutGroup>
        <p className="mt-4 text-xs text-deep-muted">Hidden modules also refuse requests on the server, not just in the menu.</p>
      </div>
    </div>
  );
}
