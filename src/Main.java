package src;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import src.controller.AppController;
import src.ui.LabSetupScreen;
import src.ui.LoginScreen;

//Application entry point for the Swing client.
public final class Main {
    //Global UI scaling for touchscreen compatibility.
    //1.00 = normal size
    //1.25 = 125% size
    //1.50 = 150% size
    //2.00 = 200% size
    //Change this value in the source code to adjust the interface.
    private static final double UI_SCALE = 1.25;

    //Prevents instantiation of the application entry-point class.
    private Main() {
    }
    
    //Creates the controller and displays the login window on Swing's event thread.
    public static void main(String[] args) {
        //Apply scaling before Swing initializes the GUI.
        //At 1.00, leave the normal system display scaling unchanged.
        if(UI_SCALE != 1.00) {
            System.setProperty("sun.java2d.uiScale", Double.toString(UI_SCALE));
        }
        // Build Swing components on the event-dispatch thread so UI events stay responsive.
        SwingUtilities.invokeLater(() -> {
            try {
                AppController controller = new AppController();
                // R1.1 first installation shows the setup; launches after show the login
                if (controller.isSetupRequired()) 
                    new LabSetupScreen(controller).setVisible(true);
                else 
                    new LoginScreen(controller).setVisible(true);
            } catch (RuntimeException ex) {
                // R1.8 never raplace damaged date with empty lab or bypass authentication
                JOptionPane.showMessageDialog(null, ex.getMessage(), "ULIMS Startup Error", JOptionPane.ERROR_MESSAGE);
            }
            
        });
    }
}
