import { PlanDemo } from '../../demos/PlanDemo'
import { TelegramDemo } from '../../demos/TelegramDemo'
import { PageHeader } from '../app/PageHeader'
import { CalendarConnection } from './CalendarConnection'
import { TelegramConnection } from './TelegramConnection'
import styles from './ConnectionsPage.module.css'

/** Where FocusPlan meets the calendar and chat apps people already use. */
export function ConnectionsPage() {
  return (
    <div className={styles.page}>
      <PageHeader title="Connections" subtitle="Bring your meetings in, take your plan with you, and run your day from a chat." />
      <div className={styles.feature}>
        <CalendarConnection />
        <PlanDemo />
      </div>
      <div className={styles.feature}>
        <TelegramConnection />
        <TelegramDemo />
      </div>
    </div>
  )
}
