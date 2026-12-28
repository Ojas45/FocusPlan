import {
  ConnectionsIcon,
  FocusIcon,
  PlannerIcon,
  ProgressIcon,
  RoomsIcon,
  ScheduleIcon,
  SettingsIcon,
  StatsIcon,
  TodayIcon,
} from '../components/icons'

export const NAV_ITEMS = [
  { to: '/today', label: 'Today', Icon: TodayIcon },
  { to: '/planner', label: 'Planner', Icon: PlannerIcon },
  { to: '/schedule', label: 'Schedule', Icon: ScheduleIcon },
  { to: '/focus', label: 'Focus', Icon: FocusIcon },
  { to: '/rooms', label: 'Rooms', Icon: RoomsIcon },
  { to: '/stats', label: 'Stats', Icon: StatsIcon },
  { to: '/progress', label: 'Progress', Icon: ProgressIcon },
  { to: '/connections', label: 'Connections', Icon: ConnectionsIcon },
  { to: '/settings', label: 'Settings', Icon: SettingsIcon },
] as const
