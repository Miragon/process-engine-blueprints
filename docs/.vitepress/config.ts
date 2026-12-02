// The knowledge base, built with the Miragon docs kit (@miragon/docs-starter). The kit sets
// everything else: base from DOCS_BASE, theme, colours light and dark, GitHub anchors, Mermaid,
// search, the legal row.
import { readFileSync } from "node:fs"
import { miragonDocs } from "@miragon/docs-starter"
import { linksOutsideDocsToGitHub } from "./repository-links"

// The owner is written once, in the root package.json (scripts/check-owner.sh).
const rootPackage = JSON.parse(readFileSync(new URL("../../package.json", import.meta.url), "utf8"))
const repo = rootPackage.repository.url.match(/github\.com\/([^/]+\/[^/.]+)/)[1]

const foundations = [
  { text: "A process engine in 10 minutes", link: "/foundations/process-engine" },
  { text: "Reading BPMN", link: "/foundations/reading-bpmn" },
  { text: "Architecture decisions", link: "/foundations/architecture-decisions" },
  { text: "Glossary", link: "/foundations/glossary" },
]

export default miragonDocs({
  repo,
  title: "Miragon Process Engine Blueprints",
  description:
    "What a process engine does, how the ways to run and integrate one differ, and which MiraVelo example shows each of them.",
  // Shows the GitHub icon without a star count while the repository has only a few stars.
  githubStars: false,
  footerMessage: "Released under the MIT License.",
  // docs/README.md is the index on GitHub and the start page of the site.
  rewrites: { "README.md": "index.md" },
  srcExclude: ["adr/0000-adr-template.md"],
  // The walkthrough links to the service it starts locally.
  ignoreDeadLinks: "localhostLinks",
  markdown: { config: (md) => md.use(linksOutsideDocsToGitHub, repo) },
  nav: [
    { text: "Start", link: "/" },
    { text: "Learning path", link: "/learning-path" },
    { text: "Choose an example", link: "/choose" },
    { text: "FAQ", link: "/faq" },
  ],
  sidebar: [
    {
      text: "Start",
      items: [
        { text: "Where should I start?", link: "/" },
        { text: "Learning path", link: "/learning-path" },
      ],
    },
    { text: "Foundations", items: foundations },
    {
      text: "Decide and try",
      items: [
        { text: "Which example do I need?", link: "/choose" },
        { text: "Walkthrough: one example end to end", link: "/walkthrough" },
      ],
    },
    {
      text: "Reference",
      items: [
        { text: "FAQ", link: "/faq" },
        { text: "Sources", link: "/sources" },
      ],
    },
    {
      text: "This repository",
      collapsed: true,
      items: [
        { text: "Maintaining", link: "/maintaining" },
        { text: "ADR-0001: One repository", link: "/adr/0001-one-repository-with-self-contained-examples" },
        { text: "ADR-0002: Root CI", link: "/adr/0002-root-ci-generated-from-the-examples" },
        { text: "ADR-0003: Starters with npx", link: "/adr/0003-starters-with-npx-from-the-repository" },
      ],
    },
  ],
})
