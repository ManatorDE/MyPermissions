package de.manator.mypermissions.web;

/**
 * Tells the user on the next page what happened
 */
record Notice(boolean error, String text) {

    static Notice success(String text) {
        return new Notice(false, text);
    }

    static Notice error(String text) {
        return new Notice(true, text);
    }
}
