package com.dablab.lepramim.importing

import java.net.URLDecoder

/** Limpeza e leitura de URL antes de salvar `urlOrigem` (regra R1, validação da T3). */
object URLCleaner {
    /** Parâmetros de rastreamento removidos pela R1 (além de todo `utm_*`). */
    val trackingParameters: Set<String> = setOf("r", "ref", "fbclid", "gclid", "mc_cid", "mc_eid")

    private val schemeRegex = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://([^/?#]*)(.*)$", RegexOption.DOT_MATCHES_ALL)

    /** Partes de um endereço com esquema e autoridade (`esquema://host…`). */
    internal data class Parts(val scheme: String, val host: String)

    /**
     * Separa esquema e host de um endereço absoluto (sem usuário nem porta), ou nulo se não tiver
     * a forma `esquema://autoridade`. Usado no lugar de `URL(string:)` + `host()` do iOS.
     */
    internal fun parts(address: String): Parts? {
        val match = schemeRegex.matchEntire(address) ?: return null
        val authority = match.groupValues[2].substringAfterLast('@')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']') + "]"
        } else {
            authority.substringBefore(':')
        }
        return Parts(match.groupValues[1].lowercase(), host)
    }

    /**
     * Diz se o texto é um endereço `http(s)` com host contendo ponto e sem espaços — a mesma
     * condição da T3 e da R24.
     */
    internal fun isWebAddress(address: String): Boolean {
        if (address.isEmpty() || address.any { it.isWhitespace() }) return false
        val p = parts(address) ?: return false
        return (p.scheme == "http" || p.scheme == "https") && p.host.contains('.')
    }

    /**
     * Remove da URL os parâmetros `utm_*`, `r`, `ref`, `fbclid`, `gclid`, `mc_cid` e `mc_eid`,
     * mantendo todo o resto, na ordem e com a codificação original (R1). Sem parâmetro
     * restante, a URL fica sem `?`.
     * @param url URL recebida (colada ou compartilhada).
     * @return a URL limpa.
     */
    fun clean(url: String): String {
        val hashIndex = url.indexOf('#')
        val beforeFragment = if (hashIndex >= 0) url.substring(0, hashIndex) else url
        val fragment = if (hashIndex >= 0) url.substring(hashIndex) else ""
        val queryIndex = beforeFragment.indexOf('?')
        if (queryIndex < 0) return url
        val base = beforeFragment.substring(0, queryIndex)
        val query = beforeFragment.substring(queryIndex + 1)
        val kept = query.split('&').filter { item ->
            val name = decode(item.substringBefore('=')).lowercase()
            !name.startsWith("utm_") && name !in trackingParameters
        }
        return if (kept.isEmpty()) base + fragment else base + "?" + kept.joinToString("&") + fragment
    }

    /**
     * Lê o texto colado na tela Adicionar como URL http(s) (T3). Aceita endereço sem esquema
     * (`exemplo.com/artigo`), completando com `https://`.
     * @return a URL, ou nulo se o texto não for um endereço web (sem espaços, http/https, host com ponto).
     */
    fun parse(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return if (isWebAddress(withScheme)) withScheme else null
    }

    /** Domínio exibido na biblioteca (ex.: `alexandresiqueira.substack.com`), sem o `www.` inicial. */
    fun domain(url: String): String? {
        val host = parts(url)?.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return if (host.startsWith("www.")) host.substring(4) else host
    }

    /** Decodifica `%xx` de um nome de parâmetro; se falhar, devolve como veio. */
    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }
}
