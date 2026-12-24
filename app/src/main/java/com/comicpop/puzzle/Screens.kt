package com.comicpop.puzzle

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.delay

private val Ink = Color(0xFF1B1B2F)
private val Paper = Color(0xFFFFF7E8)
private val Red = Color(0xFFD7263D)
private val Yellow = Color(0xFFFFD23F)

@Composable
fun ComicPopApp(game: GameViewModel) {
    val colors = lightColorScheme(
        primary = Red, background = Paper, surface = Paper,
        onBackground = Ink, onSurface = Ink
    )
    MaterialTheme(colorScheme = colors) {
        val context = LocalContext.current

        val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
            if (it != null) game.loadPhoto(it)
        }
        val cameraUri = remember {
            val folder = File(context.cacheDir, "share").apply { mkdirs() }
            FileProvider.getUriForFile(
                context, "${context.packageName}.files", File(folder, "camera.jpg")
            )
        }
        val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) {
            if (it) game.loadPhoto(cameraUri)
        }
        val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) game.importFile(it)
        }

        BackHandler(enabled = game.screen != Screen.HOME) {
            when (game.screen) {
                Screen.SIZE -> game.screen = Screen.STYLE
                else -> game.home()
            }
        }

        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(
                Modifier
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (game.screen) {
                    Screen.HOME -> {
                        Title("ComicPop")
                        Text("Turn your photo into a comic puzzle", fontSize = 20.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(24.dp))
                        BigButton("Upload photo") {
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        BigButton("Take a picture", Yellow, Ink) {
                            // Fails only on devices without a camera app
                            runCatching { camera.launch(cameraUri) }
                                .onFailure { game.error = "No camera app found." }
                        }
                        BigButton("Import friend's puzzle", Color.White, Ink) {
                            files.launch(arrayOf("*/*"))
                        }
                    }
                    Screen.STYLE -> StyleScreen(game)
                    Screen.SIZE -> SizeScreen(game)
                    Screen.PLAY -> PlayScreen(game)
                    Screen.SOLVED -> SolvedScreen(game)
                }
                if (game.busy) CircularProgressIndicator()
            }
        }

        game.lockedFile?.let { data -> PasswordDialog(game, data) }
        game.error?.let {
            AlertDialog(
                onDismissRequest = { game.error = null },
                confirmButton = { TextButton({ game.error = null }) { Text("OK") } },
                text = { Text(it) }
            )
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, fontSize = 36.sp, fontWeight = FontWeight.Black, color = Ink)

@Composable
private fun BigButton(
    text: String,
    color: Color = Red,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(3.dp, Ink),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor)
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Picture(game: GameViewModel) {
    val image = game.picture ?: return
    Image(
        image.asImageBitmap(), "Your picture",
        Modifier.fillMaxWidth().aspectRatio(1f).border(4.dp, Ink),
        contentScale = ContentScale.Fit
    )
}

@Composable
private fun StyleScreen(game: GameViewModel) {
    Title("Comic style")
    Picture(game)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilterChip(game.useComic, { game.useComic = true }, { Text("Comic") })
        FilterChip(!game.useComic, { game.useComic = false }, { Text("Original") })
    }
    OutlinedTextField(
        game.message, { game.message = it.take(120) },
        label = { Text("Secret message") },
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        game.password, { game.password = it.take(30) },
        label = { Text("Password for friend (optional)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    BigButton("Next") { game.screen = Screen.SIZE }
}

@Composable
private fun SizeScreen(game: GameViewModel) {
    val context = LocalContext.current
    Title("Piece size")
    Picture(game)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in 3..6) FilterChip(game.size == n, { game.size = n }, { Text("$n×$n") })
    }
    Text("${game.size * game.size} pieces", fontWeight = FontWeight.Bold)
    BigButton("Play it myself") { game.startPuzzle() }
    BigButton("Send to a friend", Yellow, Ink) { game.share { context.startActivity(it) } }
}

@Composable
private fun PlayScreen(game: GameViewModel) {
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (hint) {
            delay(3000)
            hint = false
        }
    }
    Title("Solve it")
    Text("Time ${clock(game.seconds)}    Moves ${game.moves}", fontWeight = FontWeight.Bold)
    if (hint) {
        Picture(game)
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until game.size) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0 until game.size) {
                        val position = row * game.size + col
                        val piece = game.order.getOrNull(position) ?: continue
                        Image(
                            game.tiles[piece].asImageBitmap(), "Piece ${position + 1}",
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(Color.White)
                                .clickable { game.tap(position) }
                                .border(
                                    if (game.selected == position) 4.dp else 1.dp,
                                    if (game.selected == position) Red else Ink
                                ),
                            contentScale = ContentScale.FillBounds
                        )
                    }
                }
            }
        }
    }
    Text("Tap two pieces to swap them")
    BigButton("Hint (3 seconds)", Yellow, Ink) { hint = true }
    BigButton("Shuffle again", Color.White, Ink) { game.shuffle() }
}

@Composable
private fun SolvedScreen(game: GameViewModel) {
    val context = LocalContext.current
    Title("Solved!")
    Picture(game)
    if (game.message.isNotBlank()) {
        Card(Modifier.fillMaxWidth(), border = BorderStroke(3.dp, Ink)) {
            Text(
                game.message, Modifier.fillMaxWidth().padding(16.dp),
                fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
        }
    }
    Text("Time ${clock(game.seconds)}    Moves ${game.moves}")
    if (game.fromFriend) {
        BigButton("Send one back") { game.home() }
    } else {
        BigButton("Send to a friend") { game.share { context.startActivity(it) } }
        BigButton("New puzzle", Color.White, Ink) { game.home() }
    }
}

@Composable
private fun PasswordDialog(game: GameViewModel, data: ByteArray) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { game.lockedFile = null },
        title = { Text("Enter password") },
        text = {
            OutlinedTextField(
                typed, { typed = it }, singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = { TextButton({ game.unlock(data, typed) }) { Text("Open") } },
        dismissButton = { TextButton({ game.lockedFile = null }) { Text("Cancel") } }
    )
}

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)
