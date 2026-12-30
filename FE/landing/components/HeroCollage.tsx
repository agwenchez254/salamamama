"use client";

import { motion, useReducedMotion } from "framer-motion";
import { Photo } from "./Photo";
import { HeroQueue } from "./HeroQueue";

const spring = { type: "spring" as const, stiffness: 90, damping: 20 };

/**
 * Photo collage: an arch and a leaf cut from photographs, sitting on colour blocks, with the live queue card overlapping.
 * Motion has one job here: the arch photo is revealed from the bottom up once, to draw the eye to the product card.
 */
export function HeroCollage() {
  const reduce = useReducedMotion();
  const pop = (delay: number) => (reduce ? {} : { initial: { opacity: 0, scale: 0.8 }, animate: { opacity: 1, scale: 1 }, transition: { ...spring, delay } });

  return (
    <div className="relative mx-auto h-[34rem] w-full max-w-[36rem] md:h-[36rem] md:max-w-none">
      {/* colour blocks sit behind the photographs */}
      <motion.div {...pop(0.35)} className="absolute right-0 top-[44%] size-44 shape-quarter-r bg-sky" aria-hidden="true" />
      <motion.div {...pop(0.25)} className="absolute left-[1%] top-[2%] size-24 rounded-full bg-sun" aria-hidden="true" />
      <motion.div {...pop(0.45)} className="absolute bottom-[10%] right-[3%] size-24 rounded-full bg-coral" aria-hidden="true" />

      <motion.div
        className="absolute right-[6%] top-0 h-[78%] w-[66%] overflow-hidden shape-arch"
        initial={reduce ? false : { clipPath: "inset(100% 0 0 0)" }}
        animate={{ clipPath: "inset(0% 0 0 0)" }}
        transition={{ duration: 0.9, ease: [0.16, 1, 0.3, 1] }}
      >
        <Photo name="sea" eager pos="50% 60%" />
      </motion.div>

      <motion.div {...pop(0.3)} className="absolute left-0 top-[26%] size-[11.5rem] overflow-hidden shape-leaf border-4 border-canvas md:size-52">
        <Photo name="door" eager />
      </motion.div>

      <div className="absolute inset-x-0 bottom-0 md:right-[4%] md:left-[6%]">
        <HeroQueue />
      </div>
    </div>
  );
}
