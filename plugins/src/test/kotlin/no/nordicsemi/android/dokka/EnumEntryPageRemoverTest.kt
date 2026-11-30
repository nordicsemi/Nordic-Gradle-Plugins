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

import org.jetbrains.dokka.DokkaSourceSetID
import org.jetbrains.dokka.DokkaSourceSetImpl
import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.model.DEnum
import org.jetbrains.dokka.model.DEnumEntry
import org.jetbrains.dokka.model.DModule
import org.jetbrains.dokka.model.DPackage
import org.jetbrains.dokka.model.doc.CustomDocTag
import org.jetbrains.dokka.model.doc.CustomTagWrapper
import org.jetbrains.dokka.model.doc.DocumentationNode
import org.jetbrains.dokka.model.doc.TagWrapper
import org.jetbrains.dokka.model.properties.PropertyContainer
import org.jetbrains.dokka.pages.ClasslikePageNode
import org.jetbrains.dokka.pages.ContentKind
import org.jetbrains.dokka.pages.ContentText
import org.jetbrains.dokka.pages.DCI
import org.jetbrains.dokka.pages.ModulePageNode
import org.jetbrains.dokka.pages.PageNode
import org.jetbrains.dokka.pages.RootPageNode
import org.jetbrains.dokka.plugability.DokkaContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class EnumEntryPageRemoverTest {

    private val sourceSet = DokkaSourceSetImpl(sourceSetID = DokkaSourceSetID("test", "main"))
    private val content = ContentText("", DCI(emptySet(), ContentKind.Main), emptySet())

    private fun entryPage(enum: String, name: String) = ClasslikePageNode(
        name = name,
        content = content,
        dri = setOf(DRI("test", "$enum.$name")),
        documentables = listOf(
            DEnumEntry(
                dri = DRI("test", "$enum.$name"),
                name = name,
                documentation = emptyMap(),
                expectPresentInSet = null,
                functions = emptyList(),
                properties = emptyList(),
                classlikes = emptyList(),
                sourceSets = setOf(sourceSet)
            )
        ),
        children = emptyList()
    )

    /** A page for a function or other member of an enum, which must never be removed. */
    private fun memberPage(name: String) = ClasslikePageNode(
        name = name,
        content = content,
        dri = setOf(DRI("test", name)),
        documentables = emptyList(),
        children = emptyList()
    )

    private fun enumDocumentable(
        name: String,
        tags: List<TagWrapper> = emptyList(),
        marked: Boolean = false,
    ) = DEnum(
        dri = DRI("test", name),
        name = name,
        entries = emptyList(),
        documentation = mapOf(sourceSet to DocumentationNode(tags)),
        expectPresentInSet = null,
        sources = emptyMap(),
        functions = emptyList(),
        properties = emptyList(),
        classlikes = emptyList(),
        visibility = emptyMap(),
        companion = null,
        constructors = emptyList(),
        supertypes = emptyMap(),
        sourceSets = setOf(sourceSet),
        isExpectActual = false,
        extra = if (marked) PropertyContainer.empty<DEnum>() + HideEntryPages else PropertyContainer.empty()
    )

    private fun enumPage(name: String, entries: List<String>, marked: Boolean = false) = ClasslikePageNode(
        name = name,
        content = content,
        dri = setOf(DRI("test", name)),
        documentables = listOf(enumDocumentable(name, marked = marked)),
        children = entries.map { entryPage(name, it) } + memberPage("describe")
    )

    private fun root(vararg enums: ClasslikePageNode): RootPageNode = ModulePageNode(
        name = "module",
        content = content,
        documentables = emptyList(),
        children = enums.toList()
    )

    private fun PageNode.childNames(enum: String) = children.single { it.name == enum }.children.map { it.name }

    // ----- Page transformer -----

    @Test
    fun `marked enum has no entry pages`() {
        val result = EnumEntryPageRemover(root(enumPage("Hidden", listOf("A", "B"), marked = true)))
        assertEquals(listOf("describe"), result.childNames("Hidden"))
    }

    @Test
    fun `enum without the tag keeps its entry pages`() {
        val result = EnumEntryPageRemover(root(enumPage("Plain", listOf("A", "B"))))
        assertEquals(listOf("A", "B", "describe"), result.childNames("Plain"))
    }

    @Test
    fun `only marked enums are changed`() {
        val result = EnumEntryPageRemover(
            root(
                enumPage("Hidden", listOf("A"), marked = true),
                enumPage("Plain", listOf("B", "C"))
            )
        )
        assertEquals(listOf("describe"), result.childNames("Hidden"))
        assertEquals(listOf("B", "C", "describe"), result.childNames("Plain"))
    }

    @Test
    fun `the result is still a root page`() {
        val result = EnumEntryPageRemover(root())
        assertTrue(result.children.isEmpty())
    }

    // ----- Documentable transformer -----

    private val transformer = EnumTagTransformer(
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DokkaContext::class.java)) { _, _, _ -> null }
            as DokkaContext
    )

    private fun tag(name: String) = CustomTagWrapper(CustomDocTag(emptyList(), name = "MARKDOWN"), name)

    private fun module(vararg enums: DEnum) = DModule(
        name = "module",
        packages = listOf(
            DPackage(
                dri = DRI("test"),
                functions = emptyList(),
                properties = emptyList(),
                classlikes = enums.toList(),
                typealiases = emptyList(),
                documentation = emptyMap(),
                expectPresentInSet = null,
                sourceSets = setOf(sourceSet),
            )
        ),
        documentation = emptyMap(),
        expectPresentInSet = null,
        sourceSets = setOf(sourceSet),
    )

    private fun List<DModule>.enum(name: String) = single().packages.single().classlikes.single { it.name == name } as DEnum

    private fun DEnum.tags() = documentation.getValue(sourceSet).children

    @Test
    fun `tag is replaced with the marker`() {
        val result = transformer(listOf(module(enumDocumentable("Hidden", listOf(tag("hideEnumEntryPages"))))))
            .enum("Hidden")
        assertNotNull(result.extra[HideEntryPages])
        assertTrue(result.tags().isEmpty())
    }

    @Test
    fun `tag name is not case sensitive`() {
        val result = transformer(listOf(module(enumDocumentable("Hidden", listOf(tag("HideEnumEntryPages"))))))
            .enum("Hidden")
        assertNotNull(result.extra[HideEntryPages])
    }

    @Test
    fun `other tags are kept`() {
        val other = tag("other")
        val result = transformer(
            listOf(module(enumDocumentable("Hidden", listOf(other, tag("hideEnumEntryPages")))))
        ).enum("Hidden")
        assertEquals(listOf<TagWrapper>(other), result.tags())
    }

    @Test
    fun `enum without the tag is not changed`() {
        val plain = enumDocumentable("Plain", listOf(tag("other")))
        val result = transformer(listOf(module(plain))).enum("Plain")
        assertNull(result.extra[HideEntryPages])
        assertEquals(plain, result)
    }

    @Test
    fun `only enums with the tag are marked`() {
        val result = transformer(
            listOf(
                module(
                    enumDocumentable("Hidden", listOf(tag("hideEnumEntryPages"))),
                    enumDocumentable("Plain"),
                )
            )
        )
        assertNotNull(result.enum("Hidden").extra[HideEntryPages])
        assertNull(result.enum("Plain").extra[HideEntryPages])
    }
}
