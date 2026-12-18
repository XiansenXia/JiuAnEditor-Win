package com.miyoshi.editor.format

import com.github.javaparser.JavaParser
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.printer.DefaultPrettyPrinter

/**
 * Java 格式化器：javaparser 解析成 AST，再用 PrettyPrinter 重新打印。
 *
 * 为什么不是 google-java-format（用户最初指定）：它内部使用
 * com.sun.tools.javac.parser.JavaTokenizer / Scanner / Tokens 等 JDK 内部类
 * （已下载 jar 逐类核实），Android 运行时没有 javac，一调用就 NoClassDefFoundError。
 * 为什么不用 org.eclipse.jdt.core：4.5 MB + 6 个 eclipse.platform 传递包，体积与适配风险过高。
 * javaparser-core 3.28.2 = 1,493,312 B，零传递依赖，是 Android 上唯一可用的 AST 方案。
 *
 * API 说明（javap 实测）：DefaultPrettyPrinter 无参构造器已内置默认配置
 * （4 空格缩进、打印注释、运算符两侧空格）。配置类 DefaultPrinterConfiguration
 * 只有 addOption/removeOption，没有链式 setter —— 那些在已废弃的
 * PrettyPrinterConfiguration 上。故这里用无参构造，不冒 API 风险。
 *
 * 语法有错时 parse 返回 problems（不抛异常），这里翻译成中文错误抛给上层；
 * Sora 的失败路径不会把副本写回编辑器，因此原内容保持不动。
 */
class JavaFormatter : LanguageFormatter {

    override val name = "Java"

    override fun format(source: String): String {
        if (source.isBlank()) return source

        val parser = JavaParser(
            ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17)
        )

        val result: ParseResult<CompilationUnit> = try {
            parser.parse(source)
        } catch (e: Throwable) {
            throw FormatterException("Java 解析异常：${e.message.orEmpty()}，未改动内容。", e)
        }

        if (!result.isSuccessful) {
            val first = result.problems.firstOrNull()
            // 位置链：Problem.location: Optional<TokenRange>
            //        → TokenRange.getBegin(): JavaToken
            //        → JavaToken.getRange(): Optional<Range>
            //        → Range.begin: Position（字段 line / column）
            val tokenRange = first?.location?.orElse(null)
            val begin = tokenRange?.begin?.range?.orElse(null)?.begin
            val where = if (begin != null) "第 ${begin.line} 行第 ${begin.column} 列：" else ""
            val msg = first?.message?.lineSequence()?.firstOrNull().orEmpty()
            throw FormatterException("Java 语法错误，未改动内容。$where$msg")
        }

        val cu = result.result.orElseThrow {
            FormatterException("Java 解析未返回语法树，未改动内容。")
        }

        return try {
            DefaultPrettyPrinter().print(cu).trimEnd() + "\n"
        } catch (e: Throwable) {
            throw FormatterException("Java 打印失败：${e.message.orEmpty()}，未改动内容。", e)
        }
    }
}
