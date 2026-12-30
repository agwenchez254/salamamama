/**
 * Image slots. These are PLACEHOLDER landscapes (Picsum), not photos of people or clinics.
 * Replace the files in /public/img with real photography (staff, wards, mothers with consent), keeping the names,
 * or edit the paths below. Slots and their shapes:
 *   sea     hero arch          door    hero leaf          sunset  journey (triage), contact
 *   hills   journey (treat)    beach   journey (billing)  forest  security arch
 */
export const IMAGES = {
  sea: { src: "/img/sea.jpg", w: 900, h: 1100 },
  door: { src: "/img/door.jpg", w: 760, h: 760 },
  sunset: { src: "/img/sunset.jpg", w: 900, h: 1000 },
  hills: { src: "/img/hills.jpg", w: 900, h: 1000 },
  beach: { src: "/img/beach.jpg", w: 900, h: 1000 },
  forest: { src: "/img/forest.jpg", w: 900, h: 1100 },
} as const;
