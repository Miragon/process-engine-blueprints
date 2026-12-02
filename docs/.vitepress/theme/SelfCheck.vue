<script setup lang="ts">
/**
 * One multiple-choice question with immediate feedback. No score, no tracking, nothing stored.
 *
 * The page writes the question as plain Markdown inside the tag: a question paragraph, a list of
 * options and a <details> with the explanation. That is what GitHub and a browser without
 * JavaScript show. With JavaScript, the same content becomes a radio group, and the explanation
 * appears once an option is chosen.
 */
import { onMounted, ref, useId } from "vue"

const props = defineProps<{ correct: string }>()

interface Option {
  letter: string
  html: string
}

const source = ref<HTMLElement>()
const question = ref("")
const options = ref<Option[]>([])
const explanation = ref("")
const chosen = ref<string>()
const group = useId()

onMounted(() => {
  const root = source.value
  const list = root?.querySelector("ul, ol")
  const details = root?.querySelector("details")
  if (!root || !list || !details) return

  question.value = root.querySelector("p")?.innerHTML ?? ""
  options.value = [...list.children].map((item, index) => ({
    letter: String.fromCharCode(65 + index),
    html: item.innerHTML,
  }))
  details.querySelector("summary")?.remove()
  explanation.value = details.innerHTML
})
</script>

<template>
  <section class="self-check" aria-label="Self-check">
    <p class="self-check-label">Self-check</p>
    <div v-show="options.length === 0" ref="source"><slot /></div>
    <template v-if="options.length > 0">
      <fieldset>
        <legend v-html="question" />
        <label v-for="option in options" :key="option.letter" :class="{ chosen: chosen === option.letter }">
          <input v-model="chosen" type="radio" :name="group" :value="option.letter" />
          <span v-html="option.html" />
        </label>
      </fieldset>
      <div class="self-check-answer" role="status">
        <template v-if="chosen">
          <p class="self-check-verdict">
            {{ chosen === props.correct ? "Correct." : "Not quite." }}
          </p>
          <div v-html="explanation" />
        </template>
      </div>
    </template>
  </section>
</template>

<style scoped>
.self-check {
  margin: 32px 0;
  padding: 20px 24px;
  border: 1px solid var(--cd-ui-linie);
  border-radius: 8px;
  background: var(--cd-ui-flaeche);
}
.self-check-label {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--cd-ui-text-leise);
}
fieldset {
  margin: 0;
  padding: 0;
  border: 0;
}
legend {
  padding: 0;
  margin-bottom: 12px;
  font-weight: 600;
  color: var(--cd-ui-text);
}
label {
  display: flex;
  gap: 12px;
  align-items: baseline;
  padding: 10px 12px;
  margin-top: 8px;
  border: 1px solid var(--cd-ui-kontur);
  border-radius: 6px;
  background: var(--cd-ui-flaeche-hoch);
  cursor: pointer;
}
label:hover {
  background: var(--cd-ui-hover);
}
label.chosen {
  border-color: var(--cd-ui-interaktion);
}
label:focus-within {
  outline: 2px solid var(--cd-ui-fokus);
  outline-offset: 2px;
}
input {
  flex: none;
  accent-color: var(--cd-ui-interaktion);
}
.self-check-answer:not(:empty) {
  margin-top: 16px;
}
.self-check-verdict {
  margin: 0;
  font-weight: 600;
}
.self-check-answer :deep(p) {
  margin: 8px 0 0;
}
</style>
