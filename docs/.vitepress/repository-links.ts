import { posix } from "node:path"
import type MarkdownIt from "markdown-it"

const docsDir = "docs"
const isRelative = (href: string) => !/^([a-z][a-z0-9+.-]*:|\/|#)/i.test(href)

/**
 * The pages are also read on GitHub, so they link to the examples with relative paths. On the site
 * such a path leaves the docs folder, so a link goes to the file on GitHub and a picture is loaded
 * from there.
 */
export function linksOutsideDocsToGitHub(md: MarkdownIt, repo: string, branch = "main") {
  const outsideDocs = (pageDir: string, path: string | null) => {
    if (!path || !isRelative(path)) return undefined
    const target = posix.normalize(posix.join(pageDir, path))
    return target.startsWith(`${docsDir}/`) || target === docsDir ? undefined : target
  }

  md.core.ruler.push("links-outside-docs-to-github", (state) => {
    const pageDir = posix.dirname(posix.join(docsDir, state.env.relativePath ?? ""))
    for (const token of state.tokens.flatMap((block) => block.children ?? [])) {
      if (token.type === "link_open") {
        const target = outsideDocs(pageDir, token.attrGet("href"))
        if (target) token.attrSet("href", `https://github.com/${repo}/blob/${branch}/${target}`)
      }
      if (token.type === "image") {
        const target = outsideDocs(pageDir, token.attrGet("src"))
        if (target) token.attrSet("src", `https://raw.githubusercontent.com/${repo}/${branch}/${target}`)
      }
    }
  })
}
