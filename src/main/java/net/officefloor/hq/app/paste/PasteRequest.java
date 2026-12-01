package net.officefloor.hq.app.paste;

/** The paste box: lines of name,amount,date,note (date may be blank, note may be absent or hold commas). */
public record PasteRequest(String text) {
}
