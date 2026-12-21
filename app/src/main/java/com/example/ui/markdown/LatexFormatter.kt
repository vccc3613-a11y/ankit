package com.example.ui.markdown

/**
 * Converts common LaTeX expressions to clean Unicode mathematical typography
 * for fast, 100% offline rendering in native Jetpack Compose.
 */
object LatexFormatter {
    private val symbolMap = linkedMapOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ε", "\\varepsilon" to "ε", "\\zeta" to "ζ", "\\eta" to "η",
        "\\theta" to "θ", "\\vartheta" to "ϑ", "\\iota" to "ι", "\\kappa" to "κ",
        "\\lambda" to "λ", "\\mu" to "μ", "\\nu" to "ν", "\\xi" to "ξ",
        "\\pi" to "π", "\\rho" to "ρ", "\\sigma" to "σ", "\\tau" to "τ",
        "\\upsilon" to "υ", "\\phi" to "φ", "\\varphi" to "φ", "\\chi" to "χ",
        "\\psi" to "ψ", "\\omega" to "ω",
        "\\Gamma" to "Γ", "\\Delta" to "Δ", "\\Theta" to "Θ", "\\Lambda" to "Λ",
        "\\Xi" to "Ξ", "\\Pi" to "Π", "\\Sigma" to "Σ", "\\Phi" to "Φ",
        "\\Psi" to "Ψ", "\\Omega" to "Ω",
        "\\infty" to "∞", "\\partial" to "∂", "\\nabla" to "∇", "\\pm" to "±",
        "\\mp" to "∓", "\\times" to "×", "\\div" to "÷", "\\cdot" to "·",
        "\\leq" to "≤", "\\le" to "≤", "\\geq" to "≥", "\\ge" to "≥",
        "\\neq" to "≠", "\\ne" to "≠", "\\approx" to "≈", "\\equiv" to "≡",
        "\\propto" to "∝", "\\sim" to "∼", "\\ll" to "≪", "\\gg" to "≫",
        "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\iint" to "∬",
        "\\oint" to "∮", "\\forall" to "∀", "\\exists" to "∃", "\\nexists" to "∄",
        "\\in" to "∈", "\\notin" to "∉", "\\subset" to "⊂", "\\subseteq" to "⊆",
        "\\supset" to "⊃", "\\supseteq" to "⊇", "\\cup" to "∪", "\\cap" to "∩",
        "\\emptyset" to "∅", "\\varnothing" to "∅",
        "\\rightarrow" to "→", "\\to" to "→", "\\leftarrow" to "←",
        "\\leftrightarrow" to "↔", "\\Rightarrow" to "⇒", "\\Leftarrow" to "⇐",
        "\\Leftrightarrow" to "⇔", "\\iff" to "⇔", "\\implies" to "⇒",
        "\\therefore" to "∴", "\\because" to "∵", "\\deg" to "°", "\\degree" to "°",
        "\\dots" to "…", "\\cdots" to "⋯", "\\ldots" to "…",
        "\\land" to "∧", "\\lor" to "∨", "\\neg" to "¬", "\\oplus" to "⊕",
        "\\otimes" to "⊗", "\\perp" to "⊥", "\\parallel" to "∥", "\\angle" to "∠",
        "\\triangle" to "△", "\\mathbb{R}" to "ℝ", "\\mathbb{N}" to "ℕ",
        "\\mathbb{Z}" to "ℤ", "\\mathbb{Q}" to "ℚ", "\\mathbb{C}" to "ℂ",
        "\\quad" to "  ", "\\qquad" to "    ", "\\," to " ", "\\;" to " ", "\\!" to "",
        "\\left" to "", "\\right" to "", "\\text{" to "", "\\mathrm{" to "",
        "\\mathbf{" to "", "\\mathit{" to ""
    )

    private val superscripts = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ', 'a' to 'ᵃ',
        'b' to 'ᵇ', 'c' to 'ᶜ', 'd' to 'ᵈ', 'e' to 'ᵉ', 'k' to 'ᵏ',
        'm' to 'ᵐ', 't' to 'ᵗ'
    )

    private val subscripts = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ',
        'm' to 'ₘ', 'n' to 'ₙ', 'o' to 'ₒ', 'p' to 'ₚ', 'r' to 'ᵣ',
        's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ'
    )

    private val fracRegex = Regex("""\\d?frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val sqrtRegex = Regex("""\\sqrt\{([^{}]+)\}""")
    private val sqrtOptRegex = Regex("""\\sqrt\[([^\]]+)\]\{([^{}]+)\}""")
    private val supBraceRegex = Regex("""\^\{([^{}]+)\}""")
    private val subBraceRegex = Regex("""_\{([^{}]+)\}""")
    private val supCharRegex = Regex("""\^([0-9a-zA-Z+-])""")
    private val subCharRegex = Regex("""_([0-9a-zA-Z+-])""")

    fun format(rawLatex: String): String {
        var result = rawLatex.trim()
        // Expand fractions and roots (two passes handle simple nesting)
        repeat(2) {
            result = fracRegex.replace(result) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                "($num) / ($den)"
            }
            result = sqrtOptRegex.replace(result) { m ->
                val n = toSuperscript(m.groupValues[1].trim())
                "${n}√(${m.groupValues[2].trim()})"
            }
            result = sqrtRegex.replace(result) { m ->
                "√(${m.groupValues[1].trim()})"
            }
        }

        // Convert known LaTeX commands (longest keys first avoids prefix collisions)
        for ((cmd, uni) in symbolMap.entries.sortedByDescending { it.key.length }) {
            result = result.replace(cmd, uni)
        }

        // Convert superscripts & subscripts
        result = supBraceRegex.replace(result) { toSuperscript(it.groupValues[1]) }
        result = subBraceRegex.replace(result) { toSubscript(it.groupValues[1]) }
        result = supCharRegex.replace(result) { toSuperscript(it.groupValues[1]) }
        result = subCharRegex.replace(result) { toSubscript(it.groupValues[1]) }

        // Clean leftover simple grouping braces from stripped commands like \text{...}
        result = result.replace("{", "").replace("}", "")
        return result.replace(Regex("""[ \t]+"""), " ").trim()
    }

    private fun toSuperscript(input: String): String {
        return if (input.all { superscripts.containsKey(it) }) {
            input.map { superscripts[it] ?: it }.joinToString("")
        } else "^($input)"
    }

    private fun toSubscript(input: String): String {
        return if (input.all { subscripts.containsKey(it) }) {
            input.map { subscripts[it] ?: it }.joinToString("")
        } else "_($input)"
    }
}
