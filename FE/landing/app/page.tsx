import { ArrowRight, Heartbeat } from "@phosphor-icons/react/ssr";
import { BillingQueue } from "@/components/BillingQueue";
import { ContactForm } from "@/components/ContactForm";
import { HeroCollage } from "@/components/HeroCollage";
import { Journey } from "@/components/Journey";
import { ModuleSwitches } from "@/components/ModuleSwitches";
import { Photo } from "@/components/Photo";
import { Reveal } from "@/components/Reveal";
import { Testimonials } from "@/components/Testimonials";
import { ThemeToggle } from "@/components/ThemeToggle";

function Brand() {
  return (
    <a href="#top" className="flex items-center gap-2.5 font-semibold tracking-tight" aria-label="UzimaLedger home">
      <span className="grid size-9 place-items-center rounded-full bg-accent text-accent-ink"><Heartbeat size={19} weight="bold" /></span>
      UzimaLedger
    </a>
  );
}

function Rows({ rows }: { rows: [string, React.ReactNode][] }) {
  return (
    <div className="rounded-2xl border border-line bg-surface p-4 text-sm shadow-lift">
      {rows.map(([k, v]) => (
        <div key={k} className="flex justify-between gap-4 border-t border-line py-2 first:border-t-0"><span className="text-muted">{k}</span><span className="text-right">{v}</span></div>
      ))}
    </div>
  );
}

export default function Page() {
  return (
    <>
      <header className="sticky top-0 z-20 border-b border-line bg-canvas/85 backdrop-blur">
        <div className="wrap flex h-16 items-center justify-between gap-4">
          <Brand />
          <nav aria-label="Sections" className="hidden gap-7 text-sm text-muted lg:flex">
            {[["Patient journey", "#journey"], ["Teams", "#teams"], ["Modules", "#modules"], ["Feedback", "#feedback"], ["Security", "#security"]].map(([l, h]) => (
              <a key={h} href={h} className="transition-colors hover:text-ink">{l}</a>
            ))}
          </nav>
          <div className="flex items-center gap-2">
            <ThemeToggle />
            <a href="#contact" className="btn btn-primary">Book a demo</a>
          </div>
        </div>
      </header>

      <main id="top">
        {/* hero: photo collage cut into shapes over colour blocks */}
        <section className="flex min-h-[calc(100dvh-4rem)] items-center py-12 md:py-16">
          <div className="wrap grid items-center gap-14 md:grid-cols-[0.9fr_1.1fr] md:gap-8">
            <div>
              <h1 className="max-w-[20ch] text-4xl sm:text-5xl">Ward, till and payroll in one system.</h1>
              <p className="mt-6 max-w-[46ch] text-lg text-muted">Patient records, maternal care, KRA eTIMS billing and optional HR and payroll, with every action on the record.</p>
              <div className="mt-8 flex flex-wrap gap-3">
                <a href="#contact" className="btn btn-primary">Book a demo <ArrowRight size={16} weight="bold" /></a>
                <a href="#journey" className="btn">See a patient&apos;s day</a>
              </div>
            </div>
            <HeroCollage />
          </div>
        </section>

        {/* journey: tabs with a colour-shifting panel */}
        <section id="journey" className="py-16 md:py-24">
          <div className="wrap">
            <Reveal className="mb-8 grid gap-3">
              <p className="eyebrow">A patient&apos;s day</p>
              <h2 className="max-w-[22ch] text-3xl md:text-4xl">From the front desk to the invoice, in one place.</h2>
            </Reveal>
            <Reveal><Journey /></Reveal>
          </div>
        </section>

        {/* bento: three teams, three colours, exactly three cells */}
        <section id="teams" className="pb-16 md:pb-24">
          <div className="wrap">
            <Reveal className="mb-8">
              <h2 className="max-w-[24ch] text-3xl md:text-4xl">Built for each team in the building.</h2>
            </Reveal>
            <div className="grid gap-5 md:grid-cols-[1.15fr_1fr] md:grid-rows-[auto_auto]">
              <Reveal className="relative flex flex-col overflow-hidden rounded-[2rem] bg-coral-soft p-7 md:row-span-2 md:p-9">
                <p className="text-sm font-semibold text-muted">SalamaMama maternal care</p>
                <h3 className="mt-2 max-w-[16ch] text-2xl md:text-3xl">Catch a danger sign in time to act.</h3>
                <p className="mt-3 max-w-[42ch] text-muted">Blood pressure, mood screening and postpartum visits sit on one timeline. Every alert shows the rule behind it.</p>
                <div className="mt-6">
                  <Rows rows={[["Reading", <span key="r" className="font-mono">168 / 112 mmHg</span>], ["Rule", "Severe-range hypertension"], ["Alert", <span key="a" className="font-semibold text-bad">Emergent</span>]]} />
                </div>
                <div className="relative mt-8 grow">
                  <div className="absolute -left-6 bottom-0 size-28 shape-quarter-r bg-coral" aria-hidden="true" />
                  <div className="relative ml-auto h-60 w-[78%] overflow-hidden shape-arch md:h-72"><Photo name="hills" pos="50% 40%" /></div>
                </div>
              </Reveal>

              <Reveal delay={0.08} className="overflow-hidden rounded-[2rem] bg-sky-soft p-7 md:p-9">
                <p className="text-sm font-semibold text-muted">Billing and KRA eTIMS</p>
                <h3 className="mt-2 text-2xl md:text-3xl">Fiscalization that never holds up care.</h3>
                <p className="mb-6 mt-3 max-w-[44ch] text-muted">Invoices go to KRA in the background. Outages retry on their own, and billing can see what is waiting.</p>
                <BillingQueue />
              </Reveal>

              <Reveal delay={0.16} className="overflow-hidden rounded-[2rem] bg-sun-soft p-7 md:p-9">
                <p className="text-sm font-semibold text-muted">HR and payroll add-on</p>
                <h3 className="mt-2 text-2xl md:text-3xl">Payroll that two people must agree on.</h3>
                <p className="mb-6 mt-3 max-w-[44ch] text-muted">The preparer cannot approve their own batch. Statutory rates are signed off before the first run.</p>
                <Rows rows={[["Batch", <span key="b" className="font-mono">November 2026</span>], ["Prepared by", "Payroll preparer"], ["Approval", <span key="p" className="font-semibold text-warn">Needs a different person</span>]]} />
                <button type="button" disabled className="btn mt-4 cursor-not-allowed opacity-60">Approve (not available to the preparer)</button>
              </Reveal>
            </div>
          </div>
        </section>

        {/* modules: interactive switches on a tinted band with shape accents */}
        <section id="modules" className="relative overflow-hidden bg-accent-soft py-16 md:py-24">
          <div className="absolute -right-16 -top-16 size-64 rounded-full bg-sun/50" aria-hidden="true" />
          <div className="absolute -bottom-20 -left-20 size-72 shape-quarter-r bg-sky/40" aria-hidden="true" />
          <div className="wrap relative">
            <Reveal className="mb-8 grid gap-3">
              <h2 className="max-w-[24ch] text-3xl md:text-4xl">Start with what you use. Add the rest later.</h2>
              <p className="max-w-[56ch] text-muted">Each module is a switch on your facility&apos;s subscription. Try them below. Turning one on needs no migration.</p>
            </Reveal>
            <Reveal><ModuleSwitches /></Reveal>
            <p className="mt-6 max-w-[70ch] text-sm text-muted">Pricing depends on facility size and modules. KRA eTIMS and SHA connections need onboarding with the relevant authority for each facility, and we walk you through it.</p>
          </div>
        </section>

        {/* testimonials: autoplay carousel */}
        <section id="feedback" className="py-16 md:py-24">
          <div className="wrap">
            <Reveal className="mb-8"><h2 className="text-3xl md:text-4xl">What teams say.</h2></Reveal>
            <Reveal><Testimonials /></Reveal>
            <p className="mt-4 text-sm text-muted">Sample feedback shown to demonstrate the layout.</p>
          </div>
        </section>

        {/* security: deep green band, arch photo on the left */}
        <section id="security" className="relative overflow-hidden bg-deep py-16 text-deep-ink md:py-24">
          <div className="wrap grid items-center gap-12 md:grid-cols-[0.8fr_1.2fr] md:gap-20">
            <Reveal className="relative mx-auto h-[26rem] w-full max-w-sm md:h-[32rem]">
              <div className="absolute -left-4 bottom-4 size-40 shape-quarter-r bg-coral" aria-hidden="true" />
              <div className="absolute -right-3 top-8 size-20 rounded-full bg-sun" aria-hidden="true" />
              <div className="relative ml-auto h-full w-[84%] overflow-hidden shape-arch"><Photo name="forest" pos="50% 70%" /></div>
            </Reveal>
            <Reveal>
              <p className="eyebrow !text-deep-muted">Security and privacy</p>
              <h2 className="mb-3 mt-3 max-w-[22ch] text-3xl md:text-4xl">Patient data is protected by design.</h2>
              <p className="max-w-[54ch] text-deep-muted">Built with the Kenya Data Protection Act in mind: identifiers are encrypted, access is limited to your facility, and every read and write is recorded.</p>
              <div className="mt-8">
                {[
                  ["Every access leaves a record", "The audit log cannot be edited or deleted, even by administrators."],
                  ["Emergency access, on the record", "A clinician can open a record outside their facility with a stated reason, and it is flagged for review."],
                  ["Encrypted identifiers", "National ID and other sensitive fields are encrypted at rest and still searchable."],
                ].map(([t, d]) => (
                  <div key={t} className="border-t border-white/15 py-5 first:border-t-0 first:pt-0">
                    <h3 className="text-lg">{t}</h3>
                    <p className="mt-1 max-w-[50ch] text-[0.94rem] text-deep-muted">{d}</p>
                  </div>
                ))}
              </div>
            </Reveal>
          </div>
        </section>

        {/* contact */}
        <section id="contact" className="py-16 md:py-24">
          <div className="wrap grid items-center gap-12 md:grid-cols-[1fr_1.05fr] md:gap-16">
            <Reveal>
              <h2 className="mb-4 max-w-[18ch] text-3xl md:text-4xl">See it with your own workflow.</h2>
              <p className="max-w-[46ch] text-muted">Tell us about your facility. We will set up a demo with the modules you care about and walk through each role.</p>
              <div className="relative mt-10 h-56 max-w-md">
                <div className="absolute -right-3 -top-4 size-20 rounded-full bg-sun" aria-hidden="true" />
                <div className="absolute -bottom-4 left-10 size-24 shape-quarter bg-sky" aria-hidden="true" />
                <div className="relative h-full w-[88%] overflow-hidden shape-leaf"><Photo name="sunset" pos="50% 50%" /></div>
              </div>
            </Reveal>
            <Reveal delay={0.08}><ContactForm /></Reveal>
          </div>
        </section>
      </main>

      <footer className="border-t border-line py-8 text-sm text-muted">
        <div className="wrap grid gap-3">
          <Brand />
          <p>Hospital management for Kenyan facilities. Screens and photographs shown are illustrations with sample names.</p>
        </div>
      </footer>
    </>
  );
}
