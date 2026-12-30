"use client";

import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { Check } from "@phosphor-icons/react";
import { useState } from "react";
import { Photo } from "./Photo";

type Tone = "accent" | "coral" | "sky";
const STEPS: { id: string; label: string; who: string; title: string; points: string[]; tone: Tone; photo: "door" | "sunset" | "hills" | "beach"; shape: string }[] = [
  { id: "register", label: "Register", who: "Front desk", tone: "accent", photo: "door", shape: "shape-leaf", title: "One record per person, with consent on file.", points: ["Duplicate national IDs are caught before a second record is created", "Consent is recorded per purpose and can be withdrawn", "Identifiers are encrypted at rest"] },
  { id: "triage", label: "Triage", who: "Nurse or midwife", tone: "coral", photo: "sunset", shape: "shape-arch", title: "The queue puts the sickest patient first.", points: ["Priority runs from Immediate to Non-urgent", "Emergency visits are never queued below Very urgent", "Priority can be revised until treatment starts"] },
  { id: "treat", label: "Treat", who: "Clinician", tone: "coral", photo: "hills", shape: "shape-leaf-flip", title: "Care is recorded where the alerts can see it.", points: ["Blood pressure and mood screening raise alerts with the rule shown", "An alert stays open until someone responds", "Corrections add a new entry; nothing is overwritten"] },
  { id: "bill", label: "Bill", who: "Billing", tone: "sky", photo: "beach", shape: "shape-arch", title: "Invoices go to KRA without slowing the ward.", points: ["Issued instantly, fiscalized in the background", "Outages retry on their own and are visible", "Claims are built from the same invoice"] },
];

const BLOCK: Record<Tone, string> = { accent: "bg-accent-soft", coral: "bg-coral-soft", sky: "bg-sky-soft" };
const FILL: Record<Tone, string> = { accent: "bg-accent", coral: "bg-coral", sky: "bg-sky" };

export function Journey() {
  const [active, setActive] = useState(0);
  const reduce = useReducedMotion();
  const step = STEPS[active];

  return (
    <div>
      <div role="tablist" aria-label="Patient journey" className="flex flex-wrap gap-2">
        {STEPS.map((s, idx) => (
          <button
            key={s.id}
            role="tab"
            id={`tab-${s.id}`}
            aria-selected={active === idx}
            aria-controls="journey-panel"
            onClick={() => setActive(idx)}
            className={`relative rounded-full px-5 py-2.5 text-sm font-medium transition-colors ${active === idx ? "text-accent-ink" : "text-muted hover:text-ink"}`}
          >
            {active === idx && <motion.span layoutId="journey-pill" className="absolute inset-0 rounded-full bg-accent" transition={{ type: "spring", stiffness: 300, damping: 30 }} />}
            <span className="relative">{idx + 1}. {s.label}</span>
          </button>
        ))}
      </div>

      <div id="journey-panel" role="tabpanel" aria-labelledby={`tab-${step.id}`} className={`mt-6 overflow-hidden rounded-[2rem] p-6 transition-colors duration-500 md:p-10 ${BLOCK[step.tone]}`}>
        <AnimatePresence mode="wait" initial={false}>
          <motion.div
            key={step.id}
            initial={reduce ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            exit={reduce ? undefined : { opacity: 0, y: -8 }}
            transition={{ duration: 0.25, ease: [0.16, 1, 0.3, 1] }}
            className="grid items-center gap-8 md:grid-cols-[1.1fr_0.9fr] md:gap-12"
          >
            <div>
              <p className="text-sm font-medium text-muted">{step.who}</p>
              <h3 className="mb-5 mt-1.5 text-2xl md:text-3xl">{step.title}</h3>
              <ul className="space-y-3 text-[0.95rem]">
                {step.points.map((p) => (
                  <li key={p} className="flex gap-3">
                    <span className={`mt-0.5 grid size-5 shrink-0 place-items-center rounded-full ${FILL[step.tone]} text-[oklch(0.22_0.02_250)]`}><Check size={12} weight="bold" /></span>
                    {p}
                  </li>
                ))}
              </ul>
            </div>
            <div className="relative mx-auto h-72 w-full max-w-sm md:h-80">
              <div className={`absolute -bottom-4 -right-4 size-40 rounded-full ${FILL[step.tone]} opacity-80`} aria-hidden="true" />
              <div className={`relative h-full w-[86%] overflow-hidden ${step.shape}`}>
                <Photo name={step.photo} />
              </div>
            </div>
          </motion.div>
        </AnimatePresence>
      </div>
    </div>
  );
}
