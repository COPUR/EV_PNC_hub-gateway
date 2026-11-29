plugins {
    `java-library`
}

dependencies {
    api(project(":hub-core"))
    implementation("org.yaml:snakeyaml:2.4")

    testImplementation(testFixtures(project(":hub-core")))
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The pinned OICP contract lives in EV_PNC_hub-contracts. Tests that compare against it read it from CONTRACTS_DIR
// (CI checks the repository out at the SHA in contracts.lock; see tools/fetch-contracts.sh).
tasks.test {
    val contractsDir = System.getenv("CONTRACTS_DIR")
        ?: listOf(rootProject.file(".contracts"), rootProject.file("../EV_PNC_hub-contracts"))
            .firstOrNull { it.exists() }
            ?.absolutePath
        ?: rootProject.file(".contracts").absolutePath
    environment("CONTRACTS_DIR", contractsDir)
}
