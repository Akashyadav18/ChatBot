package com.SpringAI.ChatBot.service;

import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MarkDownChunkingService {
//    headings detect karne ke liye regex
    private static final Pattern HEADING_PATTERN = Pattern.compile("(?m)^#{1,6}\\s+.*$");
    private final TokenTextSplitter tokenTextSplitter = TokenTextSplitter.builder()
            .withChunkSize(500)
            .withMinChunkSizeChars(200) //Small text fragment avoid karne k liye
            .withMinChunkLengthToEmbed(10) //10 char se chote chunk embedding k liye userful nahi hote.
            .withMaxNumChunks(10000) //ek oc me max chunks
            .withKeepSeparator(true)
            .build();

    private static final int OVERLAP_CHARACTERS = 200; //char overlap

    public List<Document> splitMarkdown(Document document){
        String content = document.getText();
        Matcher matcher = HEADING_PATTERN.matcher(content); //heading detect karne k liye matcher
//        Final chunks yahan collect honge.
        List<Document> finalChunks  = new ArrayList<>();
        int sectionStart=0;
        String currentHeading = "Introduction";
        // Global chunk index maintain karenge.
        int chunkIndex = 0;
        // Har heading ko structural boundary maan rahe hain.
        while (matcher.find()){
            // Introduction Heading se pehle ka content previous section hai.
            String sectionContent = content.substring(sectionStart, matcher.start()).trim();
            if(!sectionContent.isBlank()){
                 chunkIndex = processSection(sectionContent, currentHeading, document, finalChunks, chunkIndex);
            }
//            Ab current heading next section ki heading banegi.
//            Next section heading se start hoga, taaki heading content se separate na ho.
            currentHeading = matcher.group().trim();
            sectionStart = matcher.start();
        }
        // Last section ko bhi process karna zaroori hai.
        String lastSection = content.substring(sectionStart).trim();
        if (!lastSection.isBlank()) {
            chunkIndex  = processSection(lastSection, currentHeading, document, finalChunks, chunkIndex);
        }
        return finalChunks;
    }
//    Ek structural section ko token chunks mein divide karta hai.
    private int processSection(String sectionText, String sectionHeading, Document originalDocument, List<Document> finalChunks,int startingChunkIndex){
        // Original metadata copy kar rahe hain, isme source filename jaise existing value preserve hote h
        Map<String, Object> sectionMetadata = new HashMap<>(originalDocument.getMetadata());
        // current section ka Heading ko metadata mein store kar rahe hain.
        sectionMetadata.put("section", sectionHeading);
        // Heading ko text k saath attach kar rahe hain,
        // taaki embedding mein section ka context available ho.
        String enrichedSection = sectionHeading + "\n" + sectionText;
        // Structural section ko Spring AI Document mein convert.
        Document sectionDocument = new Document(enrichedSection, sectionMetadata);
//        Token-based splitting
        List<Document> tokenChunks = tokenTextSplitter.apply(List.of(sectionDocument));
//        Overlap add karna.
//        Previous chunk ke end ka text current chunk ke beginning mein repeat karenge.
        for(int i=0; i < tokenChunks.size(); i++){
            String currentText = tokenChunks.get(i).getText();
            // First chunk ke paas previous chunk nahi hota.
            if (i > 0) {

                String previousText =
                        tokenChunks.get(i - 1).getText();

                // Previous chunk ka ending text extract.
                String overlapText =
                        getOverlapText(previousText);

                // Overlap ko current chunk ke start mein add.
                if (!overlapText.isBlank()) {

                    currentText =
                            overlapText + "\n" + currentText;
                }
            }
//             Final chunk metadata. Har chunk ko unique index denge.
            Map<String, Object> chunkMetadata =
                    new HashMap<>(tokenChunks.get(i).getMetadata());

            chunkMetadata.put("section", sectionHeading);

            chunkMetadata.put(
                    "chunkIndex",
                    startingChunkIndex + i
            );

            chunkMetadata.put(
                    "chunkingStrategy",
                    "structural-token-overlap"
            );
//            Final Document create kar rahe hain.
            Document finalDocument = new Document(currentText, chunkMetadata);
            finalChunks.add(finalDocument);
        }
        // Next section ke liye updated chunk index.
        return startingChunkIndex + tokenChunks.size();
    }

    /*
     * Previous chunk ke last N characters extract karta hai.
     *
     * Word ke beech se overlap start na ho,
     * isliye nearest whitespace tak move karte hain.
     */
    private String getOverlapText(String previousText) {

        if (previousText == null || previousText.isBlank()) {
            return "";
        }

        // Agar previous text already small hai,
        // toh uska complete text overlap kar sakte hain.
        if (previousText.length() <= OVERLAP_CHARACTERS) {
            return previousText.trim();
        }

        // Overlap ka approximate starting index.
        int startIndex =
                previousText.length() - OVERLAP_CHARACTERS;

        /*
         * Word ke middle se overlap start na ho.
         * Next whitespace tak move karenge.
         */
        while (
                startIndex < previousText.length()
                        && !Character.isWhitespace(
                        previousText.charAt(startIndex)
                )
        ) {
            startIndex++;
        }

        // Extracted overlap text return.
        return previousText.substring(startIndex).trim();
    }

}
