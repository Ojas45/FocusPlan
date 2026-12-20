import { FocusIcon, PlannerIcon, RoomsIcon, StatsIcon, TodayIcon } from '../components/icons'

export const NAV_ITEMS = [
  { to: '/today', label: 'Today', Icon: TodayIcon },
  { to: '/planner', label: 'Planner', Icon: PlannerIcon },
  { to: '/focus', label: 'Focus', Icon: FocusIcon },
  { to: '/rooms', label: 'Rooms', Icon: RoomsIcon },
  { to: '/stats', label: 'Stats', Icon: StatsIcon },
] as const
