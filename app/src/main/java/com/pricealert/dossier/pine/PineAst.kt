package com.pricealert.dossier.pine

/** AST for the supported subset of Pine Script v5/v6. */
sealed class Expr {
    abstract val line: Int
    abstract val col: Int
}

class NumberExpr(val value: Double, override val line: Int, override val col: Int) : Expr()
class StringExpr(val value: String, override val line: Int, override val col: Int) : Expr()
class BoolExpr(val value: Boolean, override val line: Int, override val col: Int) : Expr()
class ColorExpr(val argb: Long, override val line: Int, override val col: Int) : Expr()
class NaExpr(override val line: Int, override val col: Int) : Expr()

/** `name` or `namespace.member` — stored as a dotted path. */
class NameExpr(val name: String, override val line: Int, override val col: Int) : Expr()

class UnaryExpr(val op: String, val operand: Expr, override val line: Int, override val col: Int) : Expr()

class BinaryExpr(
    val op: String,
    val left: Expr,
    val right: Expr,
    override val line: Int,
    override val col: Int,
) : Expr()

class TernaryExpr(
    val cond: Expr,
    val whenTrue: Expr,
    val whenFalse: Expr,
    override val line: Int,
    override val col: Int,
) : Expr()

class HistoryExpr(val target: Expr, val offset: Expr, override val line: Int, override val col: Int) : Expr()

class CallExpr(
    val callee: String,
    val args: List<Arg>,
    override val line: Int,
    override val col: Int,
) : Expr()

class Arg(val name: String?, val value: Expr)

class MemberExpr(val target: Expr, val member: String, override val line: Int, override val col: Int) : Expr()

class IndexExpr(val target: Expr, val index: Expr, override val line: Int, override val col: Int) : Expr()

class ArrayLiteral(val items: List<Expr>, override val line: Int, override val col: Int) : Expr()

/**
 * `x = if cond ... else ...` / `x = switch ...` — Pine lets a block act as a
 * value. The interpreter evaluates this in "value mode" (last expression wins).
 */
class BlockExpr(val stmts: List<Stmt>, override val line: Int, override val col: Int) : Expr()

sealed class Stmt {
    abstract val line: Int
    abstract val col: Int
}

class ExprStmt(val expr: Expr, override val line: Int, override val col: Int) : Stmt()

class DeclStmt(
    val name: String,
    val declaredType: String?,
    val isVar: Boolean,
    val value: Expr,
    override val line: Int,
    override val col: Int,
) : Stmt()

class AssignStmt(
    val name: String,
    val member: String?,
    val value: Expr,
    override val line: Int,
    override val col: Int,
) : Stmt()

class IfStmt(
    val branches: List<Pair<Expr, List<Stmt>>>,
    val elseBody: List<Stmt>?,
    override val line: Int,
    override val col: Int,
) : Stmt()

class ForStmt(
    val varName: String,
    val from: Expr,
    val to: Expr,
    val step: Expr?,
    val body: List<Stmt>,
    override val line: Int,
    override val col: Int,
) : Stmt()

/** Iteration over array values, optionally exposing their zero-based index. */
class ForInStmt(
    val indexName: String?,
    val valueName: String,
    val iterable: Expr,
    val body: List<Stmt>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class WhileStmt(
    val cond: Expr,
    val body: List<Stmt>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class BreakStmt(override val line: Int, override val col: Int) : Stmt()
class ContinueStmt(override val line: Int, override val col: Int) : Stmt()

class SwitchStmt(
    val subject: Expr?,
    val cases: List<Pair<Expr?, List<Stmt>>>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class TypeField(val name: String, val typeName: String?, val defaultValue: Expr?)

class TypeDeclStmt(
    val name: String,
    val fields: List<TypeField>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class FuncDeclStmt(
    val name: String,
    val params: List<Param>,
    val body: List<Stmt>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class MethodDeclStmt(
    val name: String,
    val params: List<Param>,
    val body: List<Stmt>,
    override val line: Int,
    override val col: Int,
) : Stmt()

class Param(val name: String, val typeName: String?, val default: Expr?)

/** Result of parsing: statements plus the header call (`indicator(...)`). */
class PineProgram(
    val version: Int,
    val header: CallExpr?,
    val statements: List<Stmt>,
    val typeDecls: Map<String, TypeDeclStmt>,
    val methods: Map<String, MethodDeclStmt>,
    val functions: Map<String, FuncDeclStmt> = emptyMap(),
)
