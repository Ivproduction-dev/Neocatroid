package org.catrobat.catroid.apkbuildV3

import android.util.Log
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Урезает копию code.xml, которая кладётся в собранное приложение.
 * Исходный проект не трогается. При любой ошибке возвращается исходный
 * XML как есть: сборка важнее урезания.
 *
 * Что убирается: XML комментарии, заметки редактора scriptNotes и
 * служебные поля заголовка, которые рантайму не нужны.
 *
 * Переменные и списки переименовываются только когда это доказуемо
 * безопасно: имя встречается в XML исключительно в определении, в
 * структурированных ссылках кирпичей и в формулах типа USER_VARIABLE или
 * USER_LIST. Если имя хоть где-то ещё встречается текстом или в атрибуте
 * (строковый литерал, LunoScript, broadcast, имя спрайта, доступ по имени),
 * такая переменная не трогается. Скрипты и пользовательские кирпичи не
 * переименовываются: на них ссылаются по имени слишком многими путями.
 */
object CodeXmlTrimmer {
    private const val TAG = "CodeXmlTrimmer"

    private val HEADER_CLEAR_FIELDS = listOf(
        "description",
        "notesAndCredits",
        "deviceName",
        "applicationBuildName",
        "applicationBuildType",
        "platformVersion",
        "tags",
        "gitRemoteUrl",
        "remixOf",
        "url",
        "userHandle",
        "dateTimeUpload",
        "mediaLicense",
        "programLicense"
    )

    fun trim(projectXml: String): String {
        return try {
            val doc = parse(projectXml) ?: return projectXml
            removeComments(doc)
            removeElementsByName(doc, "scriptNotes")
            clearHeaderFields(doc)
            renameVariablesSafely(doc)
            serialize(doc) ?: projectXml
        } catch (t: Throwable) {
            Log.w(TAG, "code.xml trim failed, using original", t)
            projectXml
        }
    }

    private fun parse(xml: String): Document? {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        factory.isXIncludeAware = false
        factory.isExpandEntityReferences = false
        return factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun serialize(doc: Document): String? {
        val transformer = TransformerFactory.newInstance().newTransformer()
        transformer.setOutputProperty(OutputKeys.METHOD, "xml")
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes")
        // Без отступов: значения строковых полей не должны обрасти пробелами
        transformer.setOutputProperty(OutputKeys.INDENT, "no")
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }

    private fun removeComments(node: Node) {
        val children = node.childNodes
        val toRemove = mutableListOf<Node>()
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.COMMENT_NODE) {
                toRemove.add(child)
            } else {
                removeComments(child)
            }
        }
        toRemove.forEach { node.removeChild(it) }
    }

    private fun removeElementsByName(doc: Document, name: String) {
        val nodes = doc.getElementsByTagName(name)
        val toRemove = mutableListOf<Node>()
        for (i in 0 until nodes.length) {
            toRemove.add(nodes.item(i))
        }
        toRemove.forEach { it.parentNode?.removeChild(it) }
    }

    private fun clearHeaderFields(doc: Document) {
        val headers = doc.getElementsByTagName("header")
        if (headers.length == 0) return
        val header = headers.item(0) as? Element ?: return
        val children = header.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element && child.tagName in HEADER_CLEAR_FIELDS) {
                child.textContent = ""
            }
            if (child is Element && child.tagName == "applicationBuildNumber") {
                child.textContent = "0"
            }
        }
    }

    private fun renameVariablesSafely(doc: Document) {
        val definitions = mutableListOf<Element>()
        for (tag in listOf("userVariable", "userList")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as? Element ?: continue
                if (childElement(element, "name") != null) {
                    definitions.add(element)
                }
            }
        }
        val names = definitions.mapNotNull { childElement(it, "name")?.textContent }
            .filter { it.length >= 3 }
            .distinct()
        if (names.isEmpty()) return

        val allText = mutableListOf<Node>()
        collectTextNodes(doc, allText)
        val attributeValues = mutableListOf<String>()
        collectAttributeValues(doc, attributeValues)

        var counter = 0
        for (name in names) {
            if (attributeValues.any { it.contains(name) }) continue
            val allowed = allText.filter { it.nodeValue?.contains(name) == true }
            if (allowed.any { !isAllowedNameNode(it, name) }) continue
            if (allowed.isEmpty()) continue

            var newName: String
            do {
                newName = "v${counter++}"
            } while (newName in names ||
                allText.any { it.nodeValue?.contains(newName) == true } ||
                attributeValues.any { it.contains(newName) }
            )
            for (node in allowed) {
                if (node.nodeValue == name) {
                    node.nodeValue = newName
                }
            }
        }
    }

    private fun isAllowedNameNode(textNode: Node, name: String): Boolean {
        if (textNode.nodeValue != name) return false
        val parent = textNode.parentNode as? Element ?: return false
        return when (parent.tagName) {
            // Определение: <userVariable><name>X</name>...</userVariable>
            "name" -> {
                val grand = parent.parentNode as? Element
                grand != null && (grand.tagName == "userVariable" || grand.tagName == "userList")
            }
            // Ссылка кирпича: <userVariable>X</userVariable>
            "userVariable", "userList" -> true
            // Формула: <type>USER_VARIABLE</type><value>X</value> у одного родителя
            "value" -> {
                val grand = parent.parentNode as? Element ?: return false
                val type = childElement(grand, "type")?.textContent
                type == "USER_VARIABLE" || type == "USER_LIST"
            }
            else -> false
        }
    }

    private fun childElement(parent: Element, name: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element && child.tagName == name) return child
        }
        return null
    }

    private fun collectTextNodes(node: Node, out: MutableList<Node>) {
        if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
            out.add(node)
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectTextNodes(children.item(i), out)
        }
    }

    private fun collectAttributeValues(node: Node, out: MutableList<String>) {
        val attributes = node.attributes
        if (attributes != null) {
            for (i in 0 until attributes.length) {
                out.add(attributes.item(i).nodeValue ?: "")
            }
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectAttributeValues(children.item(i), out)
        }
    }
}
