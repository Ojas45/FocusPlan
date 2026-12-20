import type { GoalColor } from '../api/planner'

export const GOAL_COLOR_LABELS: Record<GoalColor, string> = {
  petrol: 'Petrol',
  sage: 'Sage',
  mist: 'Mist',
  ochre: 'Ochre',
  rose: 'Rose',
  slate: 'Slate',
}

/** CSS colour for a goal; tasks without a goal get a neutral grey. */
export function goalVar(color?: GoalColor): string {
  return color ? `var(--goal-${color})` : 'var(--goal-none)'
}
