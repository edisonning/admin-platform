// Plain TS tools (notably ESLint) don't compile SFCs. vue-tsc checks each actual component and its template.
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent
  export default component
}
