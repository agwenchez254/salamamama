import { IMAGES } from "@/lib/images";

/**
 * Fills its parent (which supplies the clip shape and overflow-hidden).
 * Images are decorative placeholders, so alt is empty. When real photography replaces them, give each one a real alt.
 */
export function Photo({ name, pos = "center", eager = false }: { name: keyof typeof IMAGES; pos?: string; eager?: boolean }) {
  const i = IMAGES[name];
  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img src={i.src} alt="" width={i.w} height={i.h} loading={eager ? "eager" : "lazy"} decoding="async" className="size-full object-cover" style={{ objectPosition: pos }} />
  );
}
