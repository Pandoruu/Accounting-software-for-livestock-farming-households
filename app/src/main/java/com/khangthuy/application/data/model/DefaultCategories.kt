package com.khangthuy.application.data.model

object DefaultCategories {
    const val ID_FEED_CHICKEN = "sys_feed_chicken"
    const val ID_FEED_PIG = "sys_feed_pig"
    const val ID_MED_CHICKEN = "sys_med_chicken"
    const val ID_MED_PIG = "sys_med_pig"
    const val ID_SEED_PURCHASE = "sys_seed_purchase"
    const val ID_SELL_EGG = "sys_sell_egg"
    const val ID_SELL_PORK = "sys_sell_pork"
    const val ID_SELL_CHICKEN = "sys_sell_chicken"
    const val ID_LOSS_CHICKEN = "sys_loss_chicken"
    const val ID_LOSS_PIG = "sys_loss_pig"
    const val ID_OTHER_EXPENSE = "sys_other_expense"
    const val ID_OTHER_INCOME = "sys_other_income"

    fun build(now: Long = System.currentTimeMillis()): List<Category> = listOf(
        // Chi cố định (Cám, Thuốc, Giống, Phát sinh)
        Category(
            id = ID_FEED_CHICKEN,
            name = "Nhập cám gà",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.FEED,
            animalScope = AnimalScope.CHICKEN_LAYER,
            defaultUnit = "Bao",
            isSystem = true,
            isActive = true,
            sortOrder = 10,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_FEED_PIG,
            name = "Nhập cám lợn",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.FEED,
            animalScope = AnimalScope.PIG_MEAT,
            defaultUnit = "Bao",
            isSystem = true,
            isActive = true,
            sortOrder = 20,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_MED_CHICKEN,
            name = "Nhập thuốc cho gà",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.MEDICINE,
            animalScope = AnimalScope.CHICKEN_LAYER,
            defaultUnit = "Lọ/Gói",
            isSystem = true,
            isActive = true,
            sortOrder = 30,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_MED_PIG,
            name = "Nhập thuốc cho lợn",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.MEDICINE,
            animalScope = AnimalScope.PIG_MEAT,
            defaultUnit = "Lọ/Gói",
            isSystem = true,
            isActive = true,
            sortOrder = 40,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_SEED_PURCHASE,
            name = "Nhập con giống",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.SEED,
            animalScope = AnimalScope.ALL,
            defaultUnit = "Con",
            isSystem = true,
            isActive = true,
            sortOrder = 50,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_OTHER_EXPENSE,
            name = "Chi phát sinh khác",
            type = TransactionType.EXPENSE,
            costGroup = CostGroup.OTHER,
            animalScope = AnimalScope.ALL,
            defaultUnit = "Lần",
            isSystem = true,
            isActive = true,
            sortOrder = 90,
            createdAt = now,
            updatedAt = now
        ),
        // Thu / Bán ra
        Category(
            id = ID_SELL_EGG,
            name = "Bán trứng gà",
            type = TransactionType.INCOME,
            costGroup = CostGroup.SALE,
            animalScope = AnimalScope.CHICKEN_LAYER,
            defaultUnit = "Quả",
            isSystem = true,
            isActive = true,
            sortOrder = 10,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_SELL_PORK,
            name = "Bán thịt lợn",
            type = TransactionType.INCOME,
            costGroup = CostGroup.SALE,
            animalScope = AnimalScope.PIG_MEAT,
            defaultUnit = "Kg",
            isSystem = true,
            isActive = true,
            sortOrder = 20,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_SELL_CHICKEN,
            name = "Bán gà thải loại / gà thịt",
            type = TransactionType.INCOME,
            costGroup = CostGroup.SALE,
            animalScope = AnimalScope.CHICKEN_LAYER,
            defaultUnit = "Con",
            isSystem = true,
            isActive = true,
            sortOrder = 30,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_OTHER_INCOME,
            name = "Thu phát sinh khác",
            type = TransactionType.INCOME,
            costGroup = CostGroup.OTHER,
            animalScope = AnimalScope.ALL,
            defaultUnit = "Lần",
            isSystem = true,
            isActive = true,
            sortOrder = 90,
            createdAt = now,
            updatedAt = now
        ),
        // Thiệt hại
        Category(
            id = ID_LOSS_CHICKEN,
            name = "Chết gà",
            type = TransactionType.LOSS,
            costGroup = CostGroup.MORTALITY,
            animalScope = AnimalScope.CHICKEN_LAYER,
            defaultUnit = "Con",
            isSystem = true,
            isActive = true,
            sortOrder = 10,
            createdAt = now,
            updatedAt = now
        ),
        Category(
            id = ID_LOSS_PIG,
            name = "Chết lợn",
            type = TransactionType.LOSS,
            costGroup = CostGroup.MORTALITY,
            animalScope = AnimalScope.PIG_MEAT,
            defaultUnit = "Con",
            isSystem = true,
            isActive = true,
            sortOrder = 20,
            createdAt = now,
            updatedAt = now
        )
    )
}
