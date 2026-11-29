package com.splitmate.app.data.export

import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.PaymentEntity
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.repository.ExportSnapshot
import com.splitmate.app.data.repository.ImportSnapshot
import com.splitmate.app.domain.model.ExpenseType
import com.splitmate.app.domain.model.PaymentMethod
import com.splitmate.app.domain.model.PaymentStatus
import com.splitmate.app.domain.model.SplitMethod
import com.splitmate.app.domain.util.DateUtils
import com.splitmate.app.domain.util.MoneyCalculator

object CsvDataManager {

    private const val HEADER =
        "RECORD_TYPE,ID,REF_ID_1,REF_ID_2,NAME_OR_LABEL,DESCRIPTION_OR_NOTES,DATE_ISO,DATE_MILLIS,AMOUNT_PAISE,AMOUNT_INR,TYPE_OR_METHOD,SPLIT_OR_STATUS,EXTRA_1,EXTRA_2"

    fun exportToCsv(snapshot: ExportSnapshot): String {
        val sb = StringBuilder()
        sb.appendLine(HEADER)

        for (person in snapshot.people) {
            sb.appendLine(
                csvRow(
                    "PERSON",
                    person.id.toString(),
                    "",
                    "",
                    person.name,
                    "",
                    "",
                    person.createdAt.toString(),
                    "",
                    "",
                    "",
                    "",
                    person.phoneNumber,
                    person.upiId.orEmpty()
                )
            )
        }

        for (item in snapshot.expenses) {
            val e = item.expense
            sb.appendLine(
                csvRow(
                    "EXPENSE",
                    e.id.toString(),
                    "",
                    "",
                    e.label,
                    e.description.orEmpty(),
                    DateUtils.formatDate(e.date),
                    e.date.toString(),
                    e.totalAmountPaise.toString(),
                    MoneyCalculator.formatPlainAmount(e.totalAmountPaise, alwaysShowDecimals = true),
                    e.expenseType.name,
                    e.splitMethod?.name.orEmpty(),
                    e.createdAt.toString(),
                    e.updatedAt.toString()
                )
            )
            for (p in item.participants) {
                val part = p.participant
                sb.appendLine(
                    csvRow(
                        "PARTICIPANT",
                        part.id.toString(),
                        part.expenseId.toString(),
                        part.personId?.toString().orEmpty(),
                        p.person?.name ?: if (part.isUser) "You" else "",
                        "",
                        "",
                        "",
                        part.shareAmountPaise.toString(),
                        MoneyCalculator.formatPlainAmount(part.shareAmountPaise, alwaysShowDecimals = true),
                        part.paidAmountPaise.toString(),
                        part.paymentStatus.name,
                        part.isUser.toString(),
                        ""
                    )
                )
            }
        }

        for (pay in snapshot.payments) {
            sb.appendLine(
                csvRow(
                    "PAYMENT",
                    pay.id.toString(),
                    pay.expenseId.toString(),
                    pay.personId.toString(),
                    "",
                    pay.notes.orEmpty(),
                    DateUtils.formatDate(pay.paymentDate),
                    pay.paymentDate.toString(),
                    pay.amountPaise.toString(),
                    MoneyCalculator.formatPlainAmount(pay.amountPaise, alwaysShowDecimals = true),
                    pay.paymentMethod.name,
                    "",
                    pay.createdAt.toString(),
                    ""
                )
            )
        }

        return sb.toString()
    }

    fun parseCsv(csvContent: String): ImportSnapshot {
        val lines = parseCsvLines(csvContent)
        require(lines.isNotEmpty()) { "CSV file is empty" }

        val people = mutableListOf<PersonEntity>()
        val expenses = mutableListOf<ExpenseEntity>()
        val participants = mutableListOf<ExpenseParticipantEntity>()
        val payments = mutableListOf<PaymentEntity>()

        for (row in lines) {
            if (row.isEmpty() || row[0] == "RECORD_TYPE") continue
            when (row.getOrNull(0)) {
                "PERSON" -> {
                    val id = row.getOrNull(1)?.toLongOrNull() ?: continue
                    val name = row.getOrNull(4)?.trim().orEmpty()
                    if (name.isEmpty()) continue
                    people.add(
                        PersonEntity(
                            id = id,
                            name = name,
                            phoneNumber = row.getOrNull(12).orEmpty(),
                            upiId = row.getOrNull(13)?.ifBlank { null },
                            createdAt = row.getOrNull(7)?.toLongOrNull() ?: System.currentTimeMillis()
                        )
                    )
                }

                "EXPENSE" -> {
                    val id = row.getOrNull(1)?.toLongOrNull() ?: continue
                    val label = row.getOrNull(4)?.trim().orEmpty()
                    val dateMillis = row.getOrNull(7)?.toLongOrNull() ?: continue
                    val amountPaise = row.getOrNull(8)?.toLongOrNull() ?: continue
                    val type = row.getOrNull(10)?.let {
                        runCatching { ExpenseType.valueOf(it) }.getOrNull()
                    } ?: continue
                    val splitMethod = row.getOrNull(11)?.takeIf { it.isNotBlank() }?.let {
                        runCatching { SplitMethod.valueOf(it) }.getOrNull()
                    }
                    expenses.add(
                        ExpenseEntity(
                            id = id,
                            label = label,
                            description = row.getOrNull(5)?.ifBlank { null },
                            date = dateMillis,
                            totalAmountPaise = amountPaise,
                            expenseType = type,
                            splitMethod = splitMethod,
                            createdAt = row.getOrNull(12)?.toLongOrNull() ?: System.currentTimeMillis(),
                            updatedAt = row.getOrNull(13)?.toLongOrNull() ?: System.currentTimeMillis()
                        )
                    )
                }

                "PARTICIPANT" -> {
                    val id = row.getOrNull(1)?.toLongOrNull() ?: 0L
                    val expenseId = row.getOrNull(2)?.toLongOrNull() ?: continue
                    val personId = row.getOrNull(3)?.takeIf { it.isNotBlank() }?.toLongOrNull()
                    val sharePaise = row.getOrNull(8)?.toLongOrNull() ?: continue
                    val paidPaise = row.getOrNull(10)?.toLongOrNull() ?: 0L
                    val status = row.getOrNull(11)?.let {
                        runCatching { PaymentStatus.valueOf(it) }.getOrNull()
                    } ?: MoneyCalculator.determinePaymentStatus(sharePaise, paidPaise)
                    val isUser = row.getOrNull(12)?.toBooleanStrictOrNull() ?: (personId == null)
                    participants.add(
                        ExpenseParticipantEntity(
                            id = id,
                            expenseId = expenseId,
                            personId = personId,
                            shareAmountPaise = sharePaise,
                            paidAmountPaise = paidPaise,
                            isUser = isUser,
                            paymentStatus = status
                        )
                    )
                }

                "PAYMENT" -> {
                    val id = row.getOrNull(1)?.toLongOrNull() ?: 0L
                    val expenseId = row.getOrNull(2)?.toLongOrNull() ?: continue
                    val personId = row.getOrNull(3)?.toLongOrNull() ?: continue
                    val paymentDate = row.getOrNull(7)?.toLongOrNull() ?: System.currentTimeMillis()
                    val amountPaise = row.getOrNull(8)?.toLongOrNull() ?: continue
                    val method = row.getOrNull(10)?.let {
                        runCatching { PaymentMethod.valueOf(it) }.getOrNull()
                    } ?: PaymentMethod.OTHER
                    payments.add(
                        PaymentEntity(
                            id = id,
                            expenseId = expenseId,
                            personId = personId,
                            amountPaise = amountPaise,
                            paymentDate = paymentDate,
                            paymentMethod = method,
                            notes = row.getOrNull(5)?.ifBlank { null },
                            createdAt = row.getOrNull(12)?.toLongOrNull() ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }

        return ImportSnapshot(
            people = people,
            expenses = expenses,
            participants = participants,
            payments = payments
        )
    }

    private fun csvRow(vararg fields: String): String {
        return fields.joinToString(",") { escapeCsv(it) }
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun parseCsvLines(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < content.length) {
            val ch = content[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < content.length && content[i + 1] == '"') {
                            currentField.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        currentField.append(ch)
                    }
                }

                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(currentField.toString())
                    currentField.clear()
                }

                ch == '\r' -> {
                    if (i + 1 < content.length && content[i + 1] == '\n') i++
                    currentRow.add(currentField.toString())
                    currentField.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }

                ch == '\n' -> {
                    currentRow.add(currentField.toString())
                    currentField.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }

                else -> currentField.append(ch)
            }
            i++
        }

        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentField.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
