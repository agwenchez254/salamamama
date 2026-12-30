"use client";

import { ArrowRight } from "@phosphor-icons/react";
import { useState } from "react";

// Replace with your sales inbox, or set NEXT_PUBLIC_SALES_EMAIL at build time.
const SALES = process.env.NEXT_PUBLIC_SALES_EMAIL ?? "sales@uzimaledger.example";

export function ContactForm() {
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);

  function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    const name = String(f.get("name") ?? "").trim();
    const email = String(f.get("email") ?? "").trim();
    if (!name || !/^\S+@\S+\.\S+$/.test(email)) { setError("Enter your name and a valid work email."); setSent(false); return; }
    setError(null);
    const body = `Name: ${name}\nEmail: ${email}\nFacility: ${f.get("facility") ?? ""}\nInterested in: ${f.get("interest") ?? ""}`;
    window.location.href = `mailto:${SALES}?subject=${encodeURIComponent("UzimaLedger demo request")}&body=${encodeURIComponent(body)}`;
    setSent(true);
  }

  return (
    <form onSubmit={submit} noValidate className="panel grid gap-4 p-6 shadow-lift md:p-8">
      <label className="grid gap-1.5 text-sm font-medium">Your name<input name="name" autoComplete="name" className="field" aria-invalid={!!error} aria-describedby={error ? "form-error" : undefined} /></label>
      <label className="grid gap-1.5 text-sm font-medium">Work email<input name="email" type="email" autoComplete="email" className="field" aria-invalid={!!error} aria-describedby={error ? "form-error" : undefined} /></label>
      <label className="grid gap-1.5 text-sm font-medium">Facility<input name="facility" autoComplete="organization" className="field" /></label>
      <label className="grid gap-1.5 text-sm font-medium">What do you want to see first?
        <select name="interest" className="field"><option>Maternal care</option><option>Billing and eTIMS</option><option>HR and payroll</option><option>The whole system</option></select>
      </label>
      {error && <p id="form-error" role="alert" className="text-sm font-medium text-bad">{error}</p>}
      {sent && <p role="status" className="rounded-2xl bg-accent-soft px-4 py-2.5 text-sm">Opening your email app with the request filled in.</p>}
      <button type="submit" className="btn btn-primary justify-self-start">Book a demo <ArrowRight size={16} weight="bold" /></button>
    </form>
  );
}
