// The theme of the Miragon docs kit (@miragon/docs-starter), plus the self-check of this knowledge base.
import type { Theme } from "vitepress"
import MiragonTheme from "@miragon/docs-starter/theme"
import SelfCheck from "./SelfCheck.vue"
import "./custom.css"

export default {
  extends: MiragonTheme,
  enhanceApp({ app }) {
    app.component("SelfCheck", SelfCheck)
  },
} satisfies Theme
