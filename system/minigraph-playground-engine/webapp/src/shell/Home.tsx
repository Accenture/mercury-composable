import { useEffect } from 'react';
import { Link } from 'react-router';
import type { ModuleEntry } from './api';
import { SERVICE_LINKS } from '../kits/serviceLinks';
import styles from './Home.module.css';

/** The heading when the engine did not say what the application is called. */
export const DEFAULT_APPLICATION_NAME = 'MiniGraph Service';

interface HomeProps {
  /** the application's name, as the engine reported it; empty for none */
  name: string;
  /** the views of the registered modules */
  entries: readonly ModuleEntry[];
}

/**
 * The home view: the application's name, the views of the registered modules, and the engine's
 * information endpoints. It is what the page shows at the root when no module has its entry
 * there - outside development, with no module offered, it is the whole page.
 */
export default function Home({ name, entries }: HomeProps) {
  const title = name || DEFAULT_APPLICATION_NAME;

  useEffect(() => {
    document.title = title;
  }, [title]);

  return (
    <main className={styles.home}>
      <h1 className={styles.title}>{title}</h1>

      {entries.length > 0 && (
        <nav aria-label="Views">
          <ul className={styles.list}>
            {entries.map(entry => (
              <li key={entry.route}>
                <Link className={styles.link} to={entry.route}>{entry.title}</Link>
              </li>
            ))}
          </ul>
        </nav>
      )}

      <nav aria-label="Service endpoints">
        <h2 className={styles.heading}>Service endpoints</h2>
        <ul className={styles.list}>
          {SERVICE_LINKS.map(link => (
            <li key={link.href}>
              <a className={styles.link} href={link.href}>{link.label}</a>
            </li>
          ))}
        </ul>
      </nav>
    </main>
  );
}
