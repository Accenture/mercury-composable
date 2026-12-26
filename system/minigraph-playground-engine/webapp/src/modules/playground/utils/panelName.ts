/**
 * Panel name
 *
 * The Minigraph panel's heading can be renamed per deployment with the application property
 * `playground.panel.name`. The engine reports the name when the page asks what the application
 * is (`GET /api/ui/config`), and the shell hands it to the module. No name, or a blank one,
 * keeps the built-in title.
 */

/**
 * The heading to show: the deployment's panel name when it set one, otherwise the default title.
 *
 * @param defaultTitle the playground's own title
 * @param panelName    the name the engine reported, if any
 */
export function resolvePanelTitle(defaultTitle: string, panelName?: string | null): string {
  const name = panelName?.trim();
  return name ? name : defaultTitle;
}
