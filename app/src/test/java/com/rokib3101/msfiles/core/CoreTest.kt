package com.rokib3101.msfiles.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreTest {
    private fun temp(): File = Files.createTempDirectory("msfiles").toFile()
    private fun File.file(path: String, text: String = path) =
        File(this, path).also { it.parentFile!!.mkdirs(); it.writeText(text) }
    private fun File.dir(path: String) = File(this, path).also { it.mkdirs() }

    @Test fun copySkipKeepsExistingFile() {
        val t = temp()
        val src = t.file("a/x.txt", "new")
        val dest = t.dir("b")
        t.file("b/x.txt", "old")
        val r = FileOps(onConflict = { _, _ -> Conflict.SKIP }).copy(listOf(src), dest)
        assertEquals(1, r.skipped)
        assertEquals("old", File(dest, "x.txt").readText())
    }

    @Test fun copyReplaceAndKeepBoth() {
        val t = temp()
        val src = t.file("a/x.txt", "new")
        val dest = t.dir("b")
        t.file("b/x.txt", "old")
        FileOps(onConflict = { _, _ -> Conflict.KEEP_BOTH }).copy(listOf(src), dest)
        assertEquals("new", File(dest, "x (1).txt").readText())
        FileOps(onConflict = { _, _ -> Conflict.REPLACE }).copy(listOf(src), dest)
        assertEquals("new", File(dest, "x.txt").readText())
        assertEquals(2, dest.list()!!.size)
    }

    @Test fun replaceNeverDestroysFolderWithFile() {
        val t = temp()
        val src = t.file("a/item", "file")
        t.file("b/item/precious.txt", "keep")
        FileOps(onConflict = { _, _ -> Conflict.REPLACE }).copy(listOf(src), File(t, "b"))
        assertEquals("keep", File(t, "b/item/precious.txt").readText())
        assertEquals("file", File(t, "b/item (1)").readText())
    }

    @Test fun moveMergesFoldersAndKeepsSkippedSource() {
        val t = temp()
        t.file("a/d/one.txt", "1")
        t.file("a/d/two.txt", "new")
        t.file("b/d/two.txt", "old")
        val r = FileOps().move(listOf(File(t, "a/d")), File(t, "b"))
        assertEquals(1, r.skipped)
        assertEquals("1", File(t, "b/d/one.txt").readText())
        assertEquals("old", File(t, "b/d/two.txt").readText())
        assertEquals("new", File(t, "a/d/two.txt").readText())
        assertTrue(!File(t, "a/d/one.txt").exists())
    }

    @Test fun cannotMoveFolderIntoItself() {
        val t = temp()
        t.file("d/x.txt")
        val r = FileOps().move(listOf(File(t, "d")), t.dir("d/inner"))
        assertEquals(FailReason.INTO_ITSELF, r.failures.single().reason)
        assertTrue(File(t, "d/x.txt").exists())
    }

    @Test fun copyIntoSameFolderMakesACopyAndMoveDoesNothing() {
        val t = temp()
        val f = t.file("x.txt", "data")
        FileOps(onConflict = { _, _ -> Conflict.REPLACE }).copy(listOf(f), t)
        assertEquals("data", File(t, "x (1).txt").readText())
        FileOps().move(listOf(f), t)
        assertEquals("data", f.readText())
    }

    @Test fun cancelLeavesNoPartialFile() {
        val t = temp()
        val src = t.file("a/big.bin", "x".repeat(2_000_000))
        val dest = t.dir("c")
        var cancel = false
        val r = FileOps(isCancelled = { cancel }, onProgress = { _, _, _ -> cancel = true })
            .copy(listOf(src), dest)
        assertTrue(r.cancelled)
        assertEquals(0, dest.list()!!.size)
        assertEquals(2_000_000L, src.length())
    }

    @Test fun deleteRemovesTreeButNotLinkTargets() {
        val t = temp()
        t.file("outside/keep.txt")
        t.file("d/a/b.txt")
        Files.createSymbolicLink(File(t, "d/link").toPath(), File(t, "outside").toPath())
        FileOps().delete(listOf(File(t, "d")))
        assertTrue(!File(t, "d").exists())
        assertTrue(File(t, "outside/keep.txt").exists())
    }

    @Test fun renameNeverOverwrites() {
        val t = temp()
        val a = t.file("a.txt", "a")
        t.file("b.txt", "b")
        assertNull(FileOps.renameTo(a, "b.txt"))
        assertNull(FileOps.renameTo(a, "../x"))
        assertEquals("c.txt", FileOps.renameTo(a, "c.txt")!!.name)
    }

    @Test fun naturalSortWithFoldersFirst() {
        val t = temp()
        t.file("file10.txt")
        t.file("file2.txt")
        t.dir("zeta")
        val names = Sorting.sort(t.listFiles()!!.map { Entry.of(it) }, SortBy.NAME, true, Locale.US).map { it.name }
        assertEquals(listOf("zeta", "file2.txt", "file10.txt"), names)
    }

    @Test fun zipRoundTripAndSelectedExtract() {
        val t = temp()
        t.file("src/docs/a.txt", "A")
        t.file("src/docs/বাংলা.txt", "B")
        val zip = ZipOps.create(listOf(File(t, "src/docs")), File(t, "out.zip"))!!
        val all = ZipOps.extract(zip, t)!!
        assertEquals("B", File(all, "docs/বাংলা.txt").readText())
        val some = ZipOps.extract(zip, t, selected = setOf("docs/a.txt"))!!
        assertEquals("out (1)", some.name)
        assertEquals(listOf("a.txt"), File(some, "docs").list()!!.toList())
    }

    private fun zipOf(file: File, name: String, content: String) {
        ZipOutputStream(file.outputStream()).use {
            it.putNextEntry(ZipEntry(name)); it.write(content.toByteArray()); it.closeEntry()
        }
    }

    @Test fun zipSlipAndOversizeAreRejected() {
        val t = temp()
        val evil = File(t, "evil.zip")
        zipOf(evil, "../escaped.txt", "bad")
        assertTrue(runCatching { ZipOps.extract(evil, t) }.isFailure)
        assertTrue(!File(t, "escaped.txt").exists())
        assertTrue(!File(t, "evil").exists())
        val big = File(t, "big.zip")
        zipOf(big, "a.txt", "0123456789")
        assertTrue(runCatching { ZipOps.extract(big, t, maxBytes = 5) }.isFailure)
        assertTrue(!File(t, "big").exists())
    }

    @Test fun scanAndSearch() {
        val t = temp()
        t.file("p/photo.jpg", "x".repeat(100))
        t.file("song.mp3", "x".repeat(10))
        t.file(".hidden/secret.txt")
        val report = Scanner.scan(t, largeThreshold = 50)
        assertEquals(100L, report.categorySizes[Category.IMAGE])
        assertEquals(listOf("photo.jpg"), report.largeFiles.map { it.name })
        assertEquals(2, report.recentFiles.size)
        assertEquals(1, Scanner.search(t, "PHOTO", category = Category.IMAGE).size)
        assertEquals(0, Scanner.search(t, "secret").size)
        assertEquals(1, Scanner.search(t, "secret", includeHidden = true).size)
    }

    @Test fun trashAndRestoreNeverOverwrite() {
        val t = temp()
        val f = t.file("docs/a.txt", "one")
        assertTrue(Trash.moveToTrash(f, t))
        assertTrue(!f.exists())
        t.file("docs/a.txt", "two")
        val restored = Trash.restore(Trash.list(t).single())!!
        assertEquals("a (1).txt", restored.name)
        assertEquals("one", restored.readText())
        assertEquals("two", f.readText())
        assertEquals(0, Trash.list(t).size)
    }

    @Test fun trashRefusesRootAndItself() {
        val t = temp()
        t.file("a.txt")
        assertTrue(!Trash.moveToTrash(t, t))
        assertTrue(Trash.moveToTrash(File(t, "a.txt"), t))
        assertTrue(!Trash.moveToTrash(Trash.dir(t), t))
        assertTrue(!Trash.moveToTrash(Trash.list(t).single().file, t))
        assertEquals(0, Scanner.search(t, "a.txt", includeHidden = true).size)
    }

    @Test fun trashIgnoresTamperedRecords() {
        val t = temp()
        val volume = t.dir("volume")
        Trash.moveToTrash(volume.file("a.txt"), volume)
        val item = Trash.list(volume).single().copy(originalPath = File(t, "outside.txt").path)
        assertNull(Trash.restore(item))
        assertTrue(item.file.exists())
    }

    @Test fun purgeRemovesOnlyOldItems() {
        val t = temp()
        val day = 86_400_000L
        Trash.moveToTrash(t.file("old.txt"), t, now = 0)
        Trash.moveToTrash(t.file("new.txt"), t, now = 40 * day)
        assertEquals(0, Trash.purge(t, days = 0, now = 41 * day))
        assertEquals(1, Trash.purge(t, days = 30, now = 41 * day))
        assertEquals("new.txt", Trash.list(t).single().file.name)
    }

    @Test fun duplicatesNeedIdenticalContentAndKeepOne() {
        val t = temp()
        val head = "h".repeat(70_000)
        val tail = "t".repeat(70_000)
        val a = t.file("a.bin", head + "1" + tail)
        val b = t.file("x/b.bin", head + "1" + tail)
        t.file("c.bin", head + "2" + tail) // same size and ends, different middle
        val groups = Duplicates.find(t)
        assertEquals(setOf(a, b), groups.single().copies.map { it.file }.toSet())
        assertEquals(setOf<File>(), Duplicates.safeToDelete(groups, setOf(a, b)))
        assertEquals(setOf(b), Duplicates.safeToDelete(groups, setOf(b)))
        a.writeText("changed")
        assertEquals(setOf<File>(), Duplicates.safeToDelete(groups, setOf(b)))
    }

    @Test fun batchRenameSwapsSafelyAndRejectsClashes() {
        val t = temp()
        val two = t.file("p 02.txt", "was two")
        val one = t.file("p 01.txt", "was one")
        val options = RenameOptions(newName = "p", numbering = true)
        assertEquals(2, BatchRename.apply(BatchRename.plan(listOf(two, one), options))!!.size)
        assertEquals("was two", File(t, "p 01.txt").readText())
        assertEquals("was one", File(t, "p 02.txt").readText())
        t.file("new_p 01.txt", "other")
        val blocked = BatchRename.plan(listOf(File(t, "p 01.txt")), RenameOptions(prefix = "new_"))
        assertTrue(!blocked.single().ok)
        assertNull(BatchRename.apply(blocked))
        val same = BatchRename.plan(listOf(File(t, "p 01.txt"), File(t, "p 02.txt")), RenameOptions(newName = "z"))
        assertTrue(same.none { it.ok })
    }

    private val password = "correct horse".toCharArray()

    @Test fun vaultRoundTripSurvivesReopening() {
        val t = temp()
        val dir = File(t, "vault")
        val session = Vault(dir).create(password.copyOf(), iterations = 1000)!!
        for ((name, length) in listOf("empty" to 0, "বাংলা.txt" to 10, "exact" to (1 shl 20), "big" to (2 shl 20) + 5)) {
            val bytes = ByteArray(length) { (it % 251).toByte() }
            val source = File(t, name).also { it.writeBytes(bytes) }
            assertTrue(session.add(source))
            assertTrue(!source.exists())
        }
        assertNull(Vault(dir).create("another password".toCharArray(), iterations = 1000))
        assertNull(Vault(dir).unlock("wrong password".toCharArray()))
        val again = Vault(dir).unlock(password.copyOf())!!
        val out = t.dir("out")
        for (item in again.list()) {
            val file = again.export(item, out)!!
            assertEquals(item.size, file.length())
            assertTrue(file.readBytes().withIndex().all { it.value == (it.index % 251).toByte() })
        }
        assertEquals(4, out.list()!!.size)
    }

    @Test fun vaultRejectsDamageAndUseAfterLock() {
        val t = temp()
        val dir = File(t, "vault")
        val session = Vault(dir).create(password.copyOf(), iterations = 1000)!!
        val source = File(t, "a.bin").also { it.writeBytes(ByteArray((1 shl 20) + 100)) }
        assertTrue(session.add(source))
        val item = session.list().single()
        // Cutting off the final chunk must not yield a shorter "valid" file.
        val sealed = item.file.readBytes()
        item.file.writeBytes(sealed.copyOf(sealed.size - 120))
        assertNull(session.export(item, t.dir("out")))
        assertEquals(0, File(t, "out").list()!!.size)
        val keep = t.file("keep.txt")
        session.close()
        assertTrue(!session.add(keep))
        assertTrue(keep.exists())
    }

    @Test fun emptyFoldersIgnoreAnythingWithFiles() {
        val t = temp()
        t.dir("empty/inner/deeper")
        t.file("hidden-inside/.nomedia")
        t.dir("Android/data")
        t.file("mixed/a.txt")
        t.dir("mixed/none")
        val names = Cleanup.emptyFolders(t).map { it.relativeTo(t).path }
        assertEquals(listOf("empty", "mixed/none"), names)
    }

    @Test fun oldFilesAndSizes() {
        val t = temp()
        t.file("d/old.txt", "12345").setLastModified(1_000_000)
        t.file("d/new.txt", "1")
        assertEquals(listOf("old.txt"), Cleanup.oldFiles(t, before = 2_000_000).map { it.name })
        assertEquals(6L, Cleanup.sizes(t).single().size)
    }

    @Test fun searchByDateAndChecksum() {
        val t = temp()
        t.file("old.txt", "abc").setLastModified(1_000_000)
        val fresh = t.file("new.txt", "abc")
        assertEquals(listOf("new.txt"), Scanner.search(t, "", modifiedAfter = 2_000_000).map { it.name })
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Checksum.sha256(fresh))
        assertNull(Checksum.sha256(fresh) { true })
    }

    private fun tar(t: File, name: String, vararg args: String): File {
        val archive = File(t, name)
        val process = ProcessBuilder(listOf("tar", "-cf", archive.path) + args).directory(t).start()
        assertEquals(0, process.waitFor())
        return archive
    }

    @Test fun tarAndTarGzExtractWithLongNames() {
        val t = temp()
        val long = "n".repeat(130) + ".txt"
        t.file("src/a.txt", "A")
        t.file("src/sub/$long", "L".repeat(1000))
        for (archive in listOf(tar(t, "one.tar", "--format=gnu", "src"),
                               tar(t, "two.tar.gz", "-z", "--format=posix", "src"))) {
            val out = TarOps.extract(archive, t)!!
            assertEquals("A", File(out, "src/a.txt").readText())
            assertEquals(1000L, File(out, "src/sub/$long").length())
        }
    }

    @Test fun tarRejectsEscapesAndDamage() {
        val t = temp()
        t.file("evil.txt")
        t.dir("in")
        val archive = File(t, "evil.tar")
        ProcessBuilder("tar", "-cPf", archive.path, "../evil.txt").directory(File(t, "in")).start().waitFor()
        File(t, "evil.txt").delete()
        assertTrue(runCatching { TarOps.extract(archive, File(t, "in")) }.isFailure)
        assertTrue(!File(t, "evil.txt").exists())
        assertTrue(!File(t, "in/evil").exists())
        val junk = t.file("junk.tar", "x".repeat(2000))
        assertTrue(runCatching { TarOps.extract(junk, t) }.isFailure)
        assertTrue(!File(t, "junk").exists())
    }

    @Test fun organizerNeverOverwritesAndCanUndo() {
        val t = temp()
        t.file("a.jpg", "new")
        t.file("Images/a.jpg", "old")
        t.file("half.crdownload")
        val done = Organizer.apply(Organizer.plan(t))
        assertEquals("old", File(t, "Images/a.jpg").readText())
        assertEquals("new", File(t, "Images/a (1).jpg").readText())
        assertTrue(File(t, "half.crdownload").exists())
        assertEquals(1, Organizer.undo(done))
        assertEquals("new", File(t, "a.jpg").readText())
    }

    @Test fun onlyCleanMovesCanBeUndone() {
        val t = temp()
        t.file("a/x.txt")
        t.file("a/y.txt", "new")
        t.file("b/y.txt", "old")
        val r = FileOps(onConflict = { _, _ -> Conflict.REPLACE })
            .move(listOf(File(t, "a/x.txt"), File(t, "a/y.txt")), File(t, "b"))
        assertEquals(listOf("x.txt"), r.moved.map { it.target.name })
    }

    @Test fun smartSearchReadsOnlySmallTextFiles() {
        val t = temp()
        t.file("notes.txt", "Remember the Zebra plan")
        t.file("photo.jpg", "zebra")
        t.file("big.txt", "zebra" + "x".repeat((Scanner.CONTENT_LIMIT + 10).toInt()))
        val off = Scanner.search(t, "zebra").map { it.name }
        assertEquals(emptyList<String>(), off)
        val on = Scanner.search(t, "zebra", content = true).map { it.name }
        assertEquals(listOf("notes.txt"), on)
    }

    @Test fun folderSizeCountsFilesInside() {
        val t = temp()
        t.file("a/x.bin", "12345")
        t.file("a/b/y.bin", "123")
        assertEquals(8L, Scanner.folderSize(t))
        assertEquals(5L, Scanner.sizeOf(File(t, "a/x.bin")))
    }

    @Test fun searchFiltersBySizeRangeAndExtension() {
        val t = temp()
        t.file("a.pdf", "x".repeat(10))
        t.file("b.pdf", "x".repeat(100))
        t.file("c.jpg", "x".repeat(50))
        t.dir("folder.pdf")
        fun names(vararg args: Any?): List<String> = Scanner.search(
            t, "", null, args[0] as Long, args[1] as Long, args[2] as Set<String>
        ).map { it.name }.sorted()
        assertEquals(listOf("b.pdf"), names(20L, 0L, setOf("pdf")))
        assertEquals(listOf("a.pdf", "c.jpg"), names(0L, 60L, emptySet<String>()))
        assertEquals(listOf("a.pdf"), names(0L, 60L, setOf("pdf")))
    }

    @Test fun mergedReportAddsStorages() {
        val one = ScanReport(mapOf(Category.IMAGE to 5L), emptyList(), emptyList())
        val two = ScanReport(mapOf(Category.IMAGE to 7L, Category.AUDIO to 1L), emptyList(), emptyList())
        val merged = Scanner.merge(listOf(one, two))
        assertEquals(12L, merged.categorySizes[Category.IMAGE])
        assertEquals(1L, merged.categorySizes[Category.AUDIO])
    }
}
