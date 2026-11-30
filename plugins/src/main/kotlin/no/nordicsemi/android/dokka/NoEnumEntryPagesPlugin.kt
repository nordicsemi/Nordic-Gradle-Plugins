/*
 * Copyright (c) 2022, Nordic Semiconductor
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this list of
 * conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice, this list
 * of conditions and the following disclaimer in the documentation and/or other materials
 * provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its contributors may be
 * used to endorse or promote products derived from this software without specific prior
 * written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A
 * PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA,
 * OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY
 * OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE,
 * EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package no.nordicsemi.android.dokka

import org.jetbrains.dokka.base.DokkaBase
import org.jetbrains.dokka.base.transformers.documentables.DocumentableReplacerTransformer
import org.jetbrains.dokka.model.DClasslike
import org.jetbrains.dokka.model.DEnum
import org.jetbrains.dokka.model.DEnumEntry
import org.jetbrains.dokka.model.doc.CustomTagWrapper
import org.jetbrains.dokka.model.doc.DocumentationNode
import org.jetbrains.dokka.model.properties.ExtraProperty
import org.jetbrains.dokka.model.properties.plus
import org.jetbrains.dokka.pages.ClasslikePageNode
import org.jetbrains.dokka.pages.PageNode
import org.jetbrains.dokka.pages.RootPageNode
import org.jetbrains.dokka.plugability.DokkaContext
import org.jetbrains.dokka.plugability.DokkaPlugin
import org.jetbrains.dokka.plugability.DokkaPluginApiPreview
import org.jetbrains.dokka.plugability.PluginApiPreviewAcknowledgement
import org.jetbrains.dokka.transformers.pages.PageTransformer

/** The name of the KDoc tag, without `@`. The name is case-insensitive. */
internal const val HIDE_ENUM_ENTRY_PAGES_TAG = "hideEnumEntryPages"

/**
 * Dokka plugin that stops a separate page from being generated for each entry of enum classes
 * which have the `@hideEnumEntryPages` KDoc tag.
 *
 * ```kotlin
 * /**
 *  * The permissions.
 *  *
 *  * @hideEnumEntryPages
 *  */
 * enum class Permission { ... }
 * ```
 *
 * The entries are still listed in the "Entries" table of the enum class page, but are no longer
 * links to their own pages. The tag itself is not shown. Enums without the tag are documented as
 * usual.
 *
 * The tag is a part of the documentation, like `@hide`, so the project does not need any
 * dependency. This runs inside Dokka, not Gradle. It is added to the `dokkaPlugin` configuration
 * by the Nordic convention plugins.
 */
class NoEnumEntryPagesPlugin : DokkaPlugin() {

    /** Finds the tag and removes it from the documentation. */
    @Suppress("unused")
    val markEnumsWithTag by extending {
        plugin<DokkaBase>().preMergeDocumentableTransformer providing ::EnumTagTransformer
    }

    /** Removes the pages of entries of the marked enums. */
    @Suppress("unused")
    val removeEnumEntryPages by extending {
        plugin<DokkaBase>().htmlPreprocessors with EnumEntryPageRemover
    }

    @OptIn(DokkaPluginApiPreview::class)
    override fun pluginApiPreviewAcknowledgement() = PluginApiPreviewAcknowledgement
}

/** Added to the enums which had the tag. */
internal object HideEntryPages : ExtraProperty<DEnum>, ExtraProperty.Key<DEnum, HideEntryPages> {
    override val key: ExtraProperty.Key<DEnum, *> = this
}

/**
 * Replaces the tag with [HideEntryPages], so that the tag is not rendered on the page.
 */
internal class EnumTagTransformer(context: DokkaContext) : DocumentableReplacerTransformer(context) {

    override fun processClassLike(classlike: DClasslike): AnyWithChanges<DClasslike> {
        val (processed, changed) = super.processClassLike(classlike)
        if (processed !is DEnum || !processed.hasTag()) {
            return AnyWithChanges(processed, changed)
        }
        val documentation = processed.documentation.mapValues { (_, node) ->
            DocumentationNode(node.children.filterNot { it.isTag() })
        }
        return AnyWithChanges(
            target = processed.copy(documentation = documentation, extra = processed.extra + HideEntryPages),
            changed = true,
        )
    }

    private fun DEnum.hasTag() = documentation.values.any { node -> node.children.any { it.isTag() } }

    private fun Any.isTag() = this is CustomTagWrapper && name.equals(HIDE_ENUM_ENTRY_PAGES_TAG, ignoreCase = true)
}

internal object EnumEntryPageRemover : PageTransformer {

    override fun invoke(input: RootPageNode): RootPageNode = input.strip() as RootPageNode

    private fun PageNode.strip(): PageNode {
        val hideEntries = this is ClasslikePageNode && documentables.any { it.isMarked() }
        val kept = children
            .filterNot { hideEntries && it is ClasslikePageNode && it.documentables.firstOrNull() is DEnumEntry }
            .map { it.strip() }
        return modified(name = name, children = kept)
    }

    private fun Any.isMarked() = this is DEnum && extra[HideEntryPages] != null
}
