package com.comicpop.puzzle

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, STYLE, SIZE, PLAY, SOLVED }

private const val SIDE = 900
private const val MAX_FILE = 5 * 1024 * 1024

class GameViewModel(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf(Screen.HOME)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    var original by mutableStateOf<Bitmap?>(null)
        private set
    private var comic: Bitmap? = null
    var useComic by mutableStateOf(true)
    var message by mutableStateOf("")
    var password by mutableStateOf("")
    var size by mutableStateOf(3)
    var fromFriend by mutableStateOf(false)
        private set
    var lockedFile by mutableStateOf<ByteArray?>(null)

    var tiles by mutableStateOf<List<Bitmap>>(emptyList())
        private set
    var order by mutableStateOf<List<Int>>(emptyList())
        private set
    var selected by mutableStateOf(-1)
        private set
    var moves by mutableStateOf(0)
        private set
    var seconds by mutableStateOf(0)
        private set
    private var kinds: List<Int> = emptyList()
    private var timer: Job? = null

    val picture: Bitmap? get() = if (useComic) comic else original

    private val context get() = getApplication<Application>()

    /** Runs slow work off the main thread and shows a message if it fails. */
    private fun work(failure: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                error = failure
            } catch (e: OutOfMemoryError) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    fun loadPhoto(uri: Uri) = work("Could not open that photo.") {
        val (photo, styled) = withContext(Dispatchers.Default) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val short = minOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize(maxOf(1, short / SIDE))
            }
            // Centre crop to a square
            val side = minOf(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(
                decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side
            )
            val scaled = Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
            val pixels = IntArray(SIDE * SIDE)
            scaled.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            val filtered = Bitmap.createBitmap(
                comicFilter(pixels, SIDE, SIDE), SIDE, SIDE, Bitmap.Config.ARGB_8888
            )
            scaled to filtered
        }
        original = photo
        comic = styled
        useComic = true
        message = ""
        password = ""
        fromFriend = false
        screen = Screen.STYLE
    }

    fun startPuzzle() {
        val image = picture ?: return
        val piece = image.width / size
        tiles = List(size * size) {
            Bitmap.createBitmap(image, (it % size) * piece, (it / size) * piece, piece, piece)
        }
        kinds = tiles.indices.map { i -> tiles.indexOfFirst { it.sameAs(tiles[i]) } }
        shuffle()
        screen = Screen.PLAY
    }

    fun shuffle() {
        do {
            order = shuffled(size * size)
        } while (isSolved(order, kinds) && kinds.distinct().size > 1)
        selected = -1
        moves = 0
        seconds = 0
        timer?.cancel()
        val start = SystemClock.elapsedRealtime()
        timer = viewModelScope.launch {
            while (true) {
                delay(250)
                seconds = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
            }
        }
    }

    fun tap(position: Int) {
        if (screen != Screen.PLAY) return
        when (selected) {
            -1 -> selected = position
            position -> selected = -1
            else -> {
                order = order.toMutableList().also {
                    it[position] = order[selected]
                    it[selected] = order[position]
                }
                selected = -1
                moves++
                if (isSolved(order, kinds)) {
                    timer?.cancel()
                    screen = Screen.SOLVED
                }
            }
        }
    }

    /** Builds the encrypted file and hands the share sheet to the caller. */
    fun share(open: (Intent) -> Unit) = work("Could not create the puzzle file.") {
        val image = picture ?: return@work
        val uri = withContext(Dispatchers.Default) {
            val jpeg = ByteArrayOutputStream()
            image.compress(Bitmap.CompressFormat.JPEG, 85, jpeg)
            val data = PuzzleFile.pack(Puzzle(size, message.trim(), jpeg.toByteArray()), password)
            val folder = File(context.cacheDir, "share").apply { mkdirs() }
            val file = File(folder, "puzzle-${System.currentTimeMillis()}.cpop")
            file.writeBytes(data)
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "I made you a puzzle! Install ComicPop and open this file.")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        open(Intent.createChooser(send, "Send puzzle"))
    }

    fun importFile(uri: Uri) = work("This is not a ComicPop puzzle file.") {
        val data = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    require(out.size() <= MAX_FILE) { "File too large" }
                }
                out.toByteArray()
            }
        }
        if (PuzzleFile.needsPassword(data)) lockedFile = data else openPuzzle(data, "")
    }

    fun unlock(data: ByteArray, typed: String) = work("Wrong password, or the file is damaged.") {
        openPuzzle(data, typed)
        lockedFile = null
    }

    private suspend fun openPuzzle(data: ByteArray, typed: String) {
        val (puzzle, image) = withContext(Dispatchers.Default) {
            val puzzle = PuzzleFile.unpack(data, typed)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(puzzle.jpeg, 0, puzzle.jpeg.size, bounds)
            require(bounds.outWidth == SIDE && bounds.outHeight == SIDE)
            puzzle to BitmapFactory.decodeByteArray(puzzle.jpeg, 0, puzzle.jpeg.size)!!
        }
        original = image
        comic = image
        useComic = true
        size = puzzle.size
        message = puzzle.message
        password = ""
        fromFriend = true
        startPuzzle()
    }

    fun home() {
        timer?.cancel()
        screen = Screen.HOME
    }
}
