# CraftKit templates

Used by the `craftkit` CLI (`craftkit new`, `craftkit create`). Placeholders:

| Placeholder | Example |
| --- | --- |
| `{{workspaceName}}` | `my-server` |
| `{{id}}` / `{{name}}` | `economy` / `Economy` |
| `{{package}}` / `__packagePath__` (paths) | `com.example.economy` / `com/example/economy` |
| `{{className}}` / `__className__` (paths) | `EconomyModule` |
| `{{craftkitVersion}}`, `{{minecraftVersion}}`, `{{acceptEula}}` | `0.5.0`, `26.3`, `false` |

Files ending in `.tmpl` are renamed without the suffix (used so Gradle does not treat template
build scripts as part of the framework build).
