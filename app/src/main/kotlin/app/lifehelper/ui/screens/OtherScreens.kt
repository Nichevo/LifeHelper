package app.lifehelper.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifehelper.ui.theme.Palette

@Composable
private fun Placeholder(padding: PaddingValues, title: String, body: String, coming: String) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, color = Palette.Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Column(
            Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(body, color = Palette.Ink, fontSize = 14.sp)
            Text(coming, color = Palette.Muted, fontSize = 12.5.sp)
        }
    }
}

@Composable
fun WeekScreen(padding: PaddingValues) = Placeholder(
    padding, "Your week",
    "Mood and stress by day, the themes you wrote about most, one pattern to confirm, and a suggested focus.",
    "Arrives in milestone 5.",
)

@Composable
fun PracticesScreen(padding: PaddingValues) = Placeholder(
    padding, "Practices",
    "Short exercises linked to each prompt, plus a 2-minute stress reset.",
    "Arrives in milestone 2.",
)

@Composable
fun MeScreen(padding: PaddingValues) = Placeholder(
    padding, "Me",
    "Your focus areas, the approaches that land for you, \"What I've noticed\", and your connection web.",
    "Profile arrives in milestone 3; the connection web in milestone 6.",
)
