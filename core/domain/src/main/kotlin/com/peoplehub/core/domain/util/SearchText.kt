package com.peoplehub.core.domain.util

import java.text.Normalizer

private val CombiningMarks = Regex("\\p{Mn}+")
private val WordSeparators = Regex("[^\\p{L}\\p{N}]+")

/** Locale-independent search form shared by the directory, profile and group picker. */
fun normalizeSearchText(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(CombiningMarks, "")

/** The directory and person detail split on punctuation as well as whitespace. */
fun searchWords(query: String): List<String> = normalizeSearchText(query).split(WordSeparators).filter(String::isNotBlank)
