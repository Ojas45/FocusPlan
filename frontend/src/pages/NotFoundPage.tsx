import { Link } from 'react-router'
import styles from './app/Page.module.css'

export function NotFoundPage() {
  return (
    <div className={styles.empty} style={{ margin: '15vh auto', maxWidth: 420 }}>
      <p className={styles.emptyTitle}>Page not found</p>
      <p className={styles.emptyText}>That page doesn’t exist or has moved.</p>
      <Link to="/today">Go to Today</Link>
    </div>
  )
}
