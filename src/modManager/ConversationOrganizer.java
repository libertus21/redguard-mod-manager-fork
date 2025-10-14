package modManager;

import modManager.ConversationOrganizer;

public class ConversationOrganizer {

    public static String getConversationFolderName(String label) {
        if (label.length() < 2) {
            return label;
        }
        
        char firstChar = label.charAt(0);
        char secondChar = label.charAt(1);
        char thirdChar = label.length() > 2 ? label.charAt(2) : ' ';
        
        // Procesar según el NPC
        if (Character.toLowerCase(firstChar) == 'b') {
            return getBrennanFolderName(label);
        } else if (Character.toLowerCase(firstChar) == 'k') {
            return getKrisandraFolderName(label);
        } else {
            return String.format("%s - Diálogos", String.valueOf(firstChar).toUpperCase());
        }
    }

    public static String getBrennanFolderName(String label) {
        if (label.length() < 3) return "Brennan - Diálogos";
        
        char secondChar = label.charAt(1);
        char thirdChar = label.charAt(2);
        
        // Caso especial: cuando la segunda letra es 'o', usar la tercera letra
        if (Character.toLowerCase(secondChar) == 'o') {
            return getBrennanThirdCharTopic(thirdChar);
        }
        
        String topicName = getBrennanTopic(secondChar);
        
        if (!topicName.isEmpty() && !topicName.equals("Desconocido")) {
            return String.format("Brennan - %s", topicName);
        } else {
            return "Brennan - Diálogos";
        }
    }

    public static String getBrennanThirdCharTopic(char thirdChar) {
        switch (Character.toLowerCase(thirdChar)) {
            case 'c': return "Stros M'Kai";
            // Agregar más temas con patrón 'boXX' según se descubran
            case 'a': return "Tema A";
            case 'b': return "Tema B"; 
            case 'd': return "Tema D";
            default: return "Otros Temas";
        }
    }

    public static String getKrisandraFolderName(String label) {
        if (label.length() < 3) return "Krisandra - Diálogos";
        
        char secondChar = label.charAt(1);
        char thirdChar = label.charAt(2);
        
        // Caso especial: cuando la segunda letra es 'o', usar la tercera letra
        if (Character.toLowerCase(secondChar) == 'o') {
            return getKrisandraThirdCharTopic(thirdChar);
        }
        
        String topicName = getKrisandraTopic(secondChar);
        
        if (!topicName.isEmpty() && !topicName.equals("Desconocido")) {
            return String.format("Krisandra - %s", topicName);
        } else {
            return "Krisandra - Diálogos";
        }
    }

    public static String getKrisandraTopic(char topicChar) {
        switch (Character.toLowerCase(topicChar)) {
            case 's': return "Sentinel";
            case 't': return "Trouble from Locals";
            case 'n': return "New in Town";
            case 'f': return "Former Owner";
            case 'i': return "Iszara";
            case 'm': return "Stros M'Kai"; // m de M'Kai
            case 'r': return "Restless League";
            case 'd': return "Destruction of League";
            case 'g': return "Richton"; // g de Governor
            case 'e': return "Tiber Septim"; // e de Emperor
            case 'v': return "Empire's Victory"; // v de Victory
            case 'b': return "Baron Volag";
            case 'u': return "Smuggler's Den"; // u de Underground?
            case 'o': return "Forebears";
            case 'c': return "Incident in Old Quarter"; // c de Crowns?
            case 'w': return "War in Sentinel";
            case 'l': return "Lakene";
            case 'a': return "Flask of Lillandril";
            case 'p': return "Silver Ship"; // p de Ship
            case 'x': return "Map to Flask"; // x marca el tesoro
            case 'k': return "Soldiers Dead"; // k de killed
            case 'h': return "Soldiers Searching House"; // h de house
            case 'y': return "Bye";
            case '1': case '2': case '3': case '4': case '5': 
                return "Diálogo " + topicChar;
            default: return "Desconocido";
        }
    }

    public static String getKrisandraThirdCharTopic(char thirdChar) {
        switch (Character.toLowerCase(thirdChar)) {
            // Agregar más temas con patrón 'koXX' según se descubran
            case 'a': return "Tema A";
            case 'b': return "Tema B"; 
            case 'c': return "Tema C";
            case 'd': return "Tema D";
            default: return "Otros Temas";
        }
    }

    public static String getBrennanTopic(char topicChar) {
        switch (Character.toLowerCase(topicChar)) {
            case 'i': return "Iszara";
            case 'l': return "League";
            case 's': return "Stros M'Kai";
            case 'd': return "Draggin Tale";
            case 'e': return "Empire";
            case 'r': return "Pirate Haven";
            case 'g': return "Gremlin";
            case 'n': return "Saludo";
            case 'h': return "Saludo";
            case 'o': return "Compass";
            case 'a': return "Bye";
            case '1': case '2': case '3': case '4': case '5': 
                return "Diálogo " + topicChar;
            default: return "Desconocido";
        }
    }
}