import { posix } from "node:path"
import type MarkdownIt from "markdown-it"

const docsDir = "docs"
const isRelative = (href: string) => !/^([a-z][a-z0-9+.-]*:|\/|#)/i.test(href)

/**
 * The pages are also read on GitHub, so they link to the examples with relative paths. On the site
 * such a path leaves the docs folder, so it becomes a link to the file on GitHub.
 */
export function linksOutsideDocsToGitHub(md: MarkdownIt, repo: string, branch = "main") {
  md.core.ruler.push("links-outside-docs-to-github", (state) => {
    const pageDir = posix.dirname(posix.join(docsDir, state.env.relativePath ?? ""))
    const links = state.tokens
      .flatMap((token) => token.children ?? [])
      .filter((token) => token.type === "link_open")
    for (const link of links) {
      const href = link.attrGet("href")
      if (!href || !isRelative(href)) continue
      const target = posix.normalize(posix.join(pageDir, href))
      if (target.startsWith(`${docsDir}/`) || target === docsDir) continue
      link.attrSet("href", `https://github.com/${repo}/blob/${branch}/${target}`)
    }
  })
}
