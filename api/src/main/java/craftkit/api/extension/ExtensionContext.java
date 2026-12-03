package craftkit.api.extension;

import craftkit.api.ModuleContext;
import craftkit.api.ResourceScope;

/**
 * Context given to an {@link ExtensionFactory} when an extension instance is created.
 *
 * @param module owning module
 * @param resources scope dedicated to the extension instance; closed before the module scope
 */
public record ExtensionContext(ModuleContext module, ResourceScope resources) {}
