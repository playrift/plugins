
val engineVersion: String by rootProject.extra

dependencies {
    implementation("co.playrift:engine:$engineVersion")
    implementation("co.playrift:net-common:$engineVersion")
    implementation("co.playrift:cfg:$engineVersion")
    implementation("co.playrift:rift-project:$engineVersion")
    implementation(project(":actions-queue"))
    testImplementation(project(":actions-movement"))
    testImplementation(project(":movement-pathfinding"))
    testImplementation(project(":movement-pathfinding-bfs"))
    testRuntimeOnly(project(":skills"))
}

val packageTest = tasks.named<Test>("test")

fun registerMoveTraceGateTest(name: String, testClass: String, gate: Test.() -> Unit): TaskProvider<Test> = tasks.register<Test>(name) {
    group = "verification"
    val test = packageTest.get()
    testClassesDirs = test.testClassesDirs
    classpath = test.classpath
    useJUnitPlatform()
    forkEvery = 1
    workingDir = test.workingDir
    doFirst { workingDir.mkdirs() }
    dependsOn(":pluginsFixture")
    systemProperties(test.systemProperties)
    environment = environment.filterKeys { key -> key != "RIFT_MOVE_TRACE" }
    filter { includeTestsMatching(testClass) }
    gate()
}

val moveTraceEnvironmentTest = registerMoveTraceGateTest("moveTraceEnvironmentTest", "co.playrift.movement.direct.MoveTraceEnvironmentTest") {
    environment("RIFT_MOVE_TRACE", "1")
}

val moveTracePropertyTest = registerMoveTraceGateTest("moveTracePropertyTest", "co.playrift.movement.direct.MoveTracePropertyTest") {
    systemProperty("rift.moveTrace", "true")
}

packageTest {
    filter { excludeTestsMatching("co.playrift.movement.direct.MoveTrace*Test") }
    finalizedBy(moveTraceEnvironmentTest, moveTracePropertyTest)
}
