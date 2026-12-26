/**
 * The engine's information endpoints, which exist in every environment. The shell's home view
 * lists them, and so does the Playground's Quick Links menu.
 */
export interface ServiceLink {
  href: string;
  label: string;
}

export const SERVICE_LINKS: readonly ServiceLink[] = [
  { href: '/info',        label: 'Info' },
  { href: '/info/lib',    label: 'Libraries' },
  { href: '/info/routes', label: 'Services' },
  { href: '/health',      label: 'Health' },
  { href: '/env',         label: 'Environment' },
];
