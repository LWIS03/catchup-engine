package um.catchup.catchup.backend.board;
// CELL = 0 BEIGE (NEUTRAL)
// CELL = 1 WHITE (PLAYER 1) MAX
// CELL = 2 BLACK (PLAYER 2) MIN
public class Cell {
    String Id;
    int Color;

    Cell(String Id, int Color ){
        this.Id = Id;
        this.Color = Color;
    }

    Cell(String Id){
        this.Id = Id;
        this.Color = 0;
    }

    ////////////////////////////////////////////
    ////    GETTERS                       /////
    ///////////////////////////////////////////

    /// THIS FUNCTION RETURNS THE NAME OF THE CELL
    public String getId(){
        return this.Id;
    }

    /// THIS FUNCTION RETURNS THE COLOR OF THE CELL WEATHER IT'S EMPTY (0), PLAYER 1 (1, WHITE) OR PLAYER 2 (2, BLACK)
    public int getColor(){
        return this.Color;
    }

    ////////////////////////////////////////////
    ////    SETTERS                       /////
    ///////////////////////////////////////////

    public void SetId(String Id){
        this.Id = Id;
    }

    public void setColor(int Color){
        this.Color = Color;
    }
}
