"use client";

import { ArrowLeft, ArrowRight, Pause, Play, Quotes } from "@phosphor-icons/react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { useCallback, useEffect, useState } from "react";

/** SAMPLE feedback written to show the layout. Replace with real, permitted customer quotes before launch. */
const QUOTES = [
  { quote: "The alert shows the rule that fired, so my team trusts it and acts on it.", name: "Dr. Mercy Chebet", role: "Obstetrician", tone: "coral" },
  { quote: "When KRA was down for a morning, billing carried on and everything cleared itself afterwards.", name: "Brian Otieno", role: "Finance Manager", tone: "sky" },
  { quote: "I can finally see who prepared payroll and who approved it, without asking around.", name: "Faith Mwende", role: "HR Officer", tone: "sun" },
  { quote: "We switched on payroll for the new year without touching anything the wards use.", name: "Salim Hassan", role: "Hospital Administrator", tone: "accent" },
] as const;

const SOFT = { coral: "bg-coral-soft", sky: "bg-sky-soft", sun: "bg-sun-soft", accent: "bg-accent-soft" } as const;
const FILL = { coral: "bg-coral", sky: "bg-sky", sun: "bg-sun", accent: "bg-accent text-accent-ink" } as const;
const SHAPES = ["shape-leaf", "shape-arch", "shape-leaf-flip", "shape-arch"] as const;
const DELAY = 6500;

/**
 * Autoplay carousel. Hover or keyboard focus pauses it so readers can choose a slide; a visible button also stops it for good
 * (WCAG 2.2.2). Reduced-motion visitors start paused.
 */
export function Testimonials() {
  const reduce = useReducedMotion();
  const [index, setIndex] = useState(0);
  const [playing, setPlaying] = useState(true);
  const [hold, setHold] = useState(false);
  const [run, setRun] = useState(0); // bumps to restart the progress bar and timer together
  const auto = playing && !hold && !reduce;

  const go = useCallback((n: number) => { setIndex((n + QUOTES.length) % QUOTES.length); setRun((r) => r + 1); }, []);

  /** Leaving the carousel restarts the timer and the progress bar together, so they never drift apart. */
  const release = useCallback(() => { setHold(false); setRun((r) => r + 1); }, []);

  useEffect(() => {
    if (!auto) return;
    const t = setTimeout(() => go(index + 1), DELAY);
    return () => clearTimeout(t);
  }, [auto, index, run, go]);

  const q = QUOTES[index];
  return (
    <section
      aria-roledescription="carousel"
      aria-label="Customer feedback"
      onMouseEnter={() => setHold(true)}
      onMouseLeave={release}
      onFocusCapture={() => setHold(true)}
      onBlurCapture={release}
      className={`overflow-hidden rounded-[2rem] p-6 transition-colors duration-700 md:p-12 ${SOFT[q.tone]}`}
    >
      <div className="grid items-center gap-8 md:grid-cols-[0.55fr_1.45fr] md:gap-14">
        <div className="relative mx-auto h-52 w-52 md:h-72 md:w-72" aria-hidden="true">
          <AnimatePresence mode="wait" initial={false}>
            <motion.div
              key={index}
              initial={reduce ? false : { opacity: 0, scale: 0.9, rotate: -4 }}
              animate={{ opacity: 1, scale: 1, rotate: 0 }}
              exit={reduce ? undefined : { opacity: 0, scale: 0.95 }}
              transition={{ type: "spring", stiffness: 110, damping: 18 }}
              className={`grid size-full place-items-center ${FILL[q.tone]} ${SHAPES[index]}`}
            >
              <span className="text-6xl font-semibold tracking-tight text-[oklch(0.22_0.02_250)] md:text-7xl">{q.name.replace("Dr. ", "").split(" ").map((p) => p[0]).join("")}</span>
            </motion.div>
          </AnimatePresence>
        </div>

        <div>
          <Quotes size={36} weight="fill" className="mb-3 text-ink/30" aria-hidden="true" />
          <div aria-live={auto ? "off" : "polite"} className="min-h-[10.5rem]">
            <AnimatePresence mode="wait" initial={false}>
              <motion.figure
                key={index}
                role="group"
                aria-roledescription="slide"
                aria-label={`${index + 1} of ${QUOTES.length}`}
                initial={reduce ? false : { opacity: 0, y: 12 }}
                animate={{ opacity: 1, y: 0 }}
                exit={reduce ? undefined : { opacity: 0, y: -8 }}
                transition={{ duration: 0.3, ease: [0.16, 1, 0.3, 1] }}
              >
                <blockquote className="max-w-[34ch] text-2xl font-medium leading-snug tracking-tight md:text-3xl">&ldquo;{q.quote}&rdquo;</blockquote>
                <figcaption className="mt-5 text-sm"><span className="font-semibold">{q.name}</span><span className="text-muted">, {q.role}</span></figcaption>
              </motion.figure>
            </AnimatePresence>
          </div>

          <div className="mt-6 flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-2" role="tablist" aria-label="Choose a testimonial">
              {QUOTES.map((x, n) => (
                <button
                  key={x.name}
                  role="tab"
                  aria-selected={n === index}
                  aria-label={`Show feedback from ${x.name}`}
                  onClick={() => go(n)}
                  className="relative h-2.5 overflow-hidden rounded-full bg-ink/15 transition-[width] duration-300"
                  style={{ width: n === index ? 44 : 10 }}
                >
                  {n === index && (
                    <span
                      key={run}
                      className="absolute inset-0 origin-left rounded-full bg-ink"
                      style={playing && !reduce ? { animation: `fill ${DELAY}ms linear forwards`, animationPlayState: hold ? "paused" : "running" } : { transform: "scaleX(1)" }}
                    />
                  )}
                </button>
              ))}
            </div>
            <div className="ml-auto flex items-center gap-2">
              <button type="button" onClick={() => go(index - 1)} aria-label="Previous testimonial" className="grid size-10 place-items-center rounded-full border border-ink/15 bg-surface/70 transition-transform hover:bg-surface active:scale-95"><ArrowLeft size={16} weight="bold" /></button>
              <button type="button" onClick={() => go(index + 1)} aria-label="Next testimonial" className="grid size-10 place-items-center rounded-full border border-ink/15 bg-surface/70 transition-transform hover:bg-surface active:scale-95"><ArrowRight size={16} weight="bold" /></button>
              <button type="button" onClick={() => setPlaying((p) => !p)} aria-label={playing && !reduce ? "Pause autoplay" : "Start autoplay"} className="grid size-10 place-items-center rounded-full border border-ink/15 bg-surface/70 transition-transform hover:bg-surface active:scale-95">
                {playing && !reduce ? <Pause size={16} weight="fill" /> : <Play size={16} weight="fill" />}
              </button>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
