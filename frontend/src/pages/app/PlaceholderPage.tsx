import type { ComponentType, SVGProps } from 'react'
import { PageHeader } from './PageHeader'
import styles from './Page.module.css'

type Props = {
  title: string
  subtitle: string
  emptyTitle: string
  emptyText: string
  Icon: ComponentType<SVGProps<SVGSVGElement>>
}

export function PlaceholderPage({ title, subtitle, emptyTitle, emptyText, Icon }: Props) {
  return (
    <div className={styles.page}>
      <PageHeader title={title} subtitle={subtitle} />
      <section className={styles.empty}>
        <span className={styles.emptyIcon}>
          <Icon width={22} height={22} />
        </span>
        <p className={styles.emptyTitle}>{emptyTitle}</p>
        <p className={styles.emptyText}>{emptyText}</p>
      </section>
    </div>
  )
}
