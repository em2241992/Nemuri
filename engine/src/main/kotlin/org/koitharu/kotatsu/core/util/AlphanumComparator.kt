package org.koitharu.kotatsu.core.util

class AlphanumComparator : Comparator<String> {

	override fun compare(s1: String?, s2: String?): Int {
		if (s1 === s2) return 0
		if (s1 == null || s2 == null) return 0

		var i1 = 0
		var i2 = 0
		val len1 = s1.length
		val len2 = s2.length

		while (i1 < len1 && i2 < len2) {
			val d1 = s1[i1].isDigit()
			val d2 = s2[i2].isDigit()
			if (d1 && d2) {
				val start1 = i1
				while (i1 < len1 && s1[i1].isDigit()) i1++
				val start2 = i2
				while (i2 < len2 && s2[i2].isDigit()) i2++

				var nz1 = start1
				while (nz1 < i1 && s1[nz1] == '0') nz1++
				var nz2 = start2
				while (nz2 < i2 && s2[nz2] == '0') nz2++

				val sigLen1 = i1 - nz1
				val sigLen2 = i2 - nz2
				if (sigLen1 != sigLen2) return sigLen1 - sigLen2

				for (k in 0 until sigLen1) {
					val diff = s1[nz1 + k] - s2[nz2 + k]
					if (diff != 0) return diff
				}
				// Tie-break equal numeric values by raw chunk length ("01" before "1")
				val rawLenDiff = (i2 - start2) - (i1 - start1)
				if (rawLenDiff != 0) return rawLenDiff
			} else if (d1 != d2) {
				return s1[i1] - s2[i2]
			} else {
				while (i1 < len1 && i2 < len2 && !s1[i1].isDigit() && !s2[i2].isDigit()) {
					val diff = s1[i1] - s2[i2]
					if (diff != 0) return diff
					i1++
					i2++
				}
			}
		}
		return (len1 - i1) - (len2 - i2)
	}
}
