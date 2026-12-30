/** Risk presentation: label + icon + colour token together, so meaning never relies on colour alone. */
export const SEVERITY: Record<string, { label: string; icon: string; cls: string }> = {
  EMERGENT: { label: 'Emergent', icon: 'ph-siren', cls: 'text-risk-emergent' },
  URGENT: { label: 'Urgent', icon: 'ph-warning', cls: 'text-risk-urgent' },
  ELEVATED: { label: 'Elevated', icon: 'ph-warning-diamond', cls: 'text-risk-elevated' },
  ROUTINE: { label: 'Routine', icon: 'ph-check-circle', cls: 'text-risk-routine' },
};
export const sev = (s: string | null | undefined) => SEVERITY[s ?? ''] ?? SEVERITY['ROUTINE'];

export function gestation(days: number): string { return `${Math.floor(days / 7)}w ${days % 7}d`; }
