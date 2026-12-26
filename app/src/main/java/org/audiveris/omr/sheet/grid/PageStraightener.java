//------------------------------------------------------------------------------------------------//
//                                                                                                //
//                              P a g e S t r a i g h t e n e r                                   //
//                                                                                                //
//------------------------------------------------------------------------------------------------//
// <editor-fold defaultstate="collapsed" desc="hdr">
//
//  Copyright © Audiveris 2026. All rights reserved.
//
//  This program is free software: you can redistribute it and/or modify it under the terms of the
//  GNU Affero General Public License as published by the Free Software Foundation, either version
//  3 of the License, or (at your option) any later version.
//
//  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
//  without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
//  See the GNU Affero General Public License for more details.
//
//  You should have received a copy of the GNU Affero General Public License along with this
//  program.  If not, see <http://www.gnu.org/licenses/>.
//------------------------------------------------------------------------------------------------//
// </editor-fold>
package org.audiveris.omr.sheet.grid;

import org.audiveris.omr.constant.Constant;
import org.audiveris.omr.constant.ConstantSet;
import org.audiveris.omr.run.Orientation;
import org.audiveris.omr.run.RunTable;
import org.audiveris.omr.run.RunTableFactory;
import org.audiveris.omr.sheet.Picture;
import org.audiveris.omr.sheet.Sheet;
import org.audiveris.omr.sheet.Staff;
import org.audiveris.omr.util.HorizontalSide;
import static org.audiveris.omr.util.HorizontalSide.LEFT;
import static org.audiveris.omr.util.HorizontalSide.RIGHT;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ij.process.ByteProcessor;

import java.awt.geom.Point2D;
import java.util.Arrays;
import java.util.List;

/**
 * Class <code>PageStraightener</code> straightens a page whose left or right side leans with
 * respect to its staff lines, as is often the case when a book is scanned or photographed.
 * <p>
 * Barlines retrieval, and many further steps, assume that vertical lines are perpendicular to staff
 * lines. When this is not the case, staves are not connected into systems.
 * <p>
 * The lean of each side is measured on the ends of consecutive staves. We use the median value, to
 * get rid of indented systems and of partial staves.
 * If lean is significant, the four corners of the music are mapped onto a true rectangle.
 *
 * @author Audiveris contributors
 */
public class PageStraightener
{
    //~ Static fields/initializers -----------------------------------------------------------------

    private static final Constants constants = new Constants();

    private static final Logger logger = LoggerFactory.getLogger(PageStraightener.class);

    //~ Instance fields ----------------------------------------------------------------------------

    private final Sheet sheet;

    //~ Constructors -------------------------------------------------------------------------------

    /**
     * Creates a <code>PageStraightener</code> object.
     *
     * @param sheet the related sheet, with its staves and skew already retrieved
     */
    public PageStraightener (Sheet sheet)
    {
        this.sheet = sheet;
    }

    //~ Methods ------------------------------------------------------------------------------------

    //------------//
    // straighten //
    //------------//
    /**
     * Straighten the sheet binary image, if so needed.
     *
     * @return true if the image has been modified
     */
    public boolean straighten ()
    {
        final List<Staff> staves = sheet.getStaffManager().getStaves();

        if (staves.size() < constants.minStaffCount.getValue()) {
            return false;
        }

        final Side left = new Side(staves, LEFT);
        final Side right = new Side(staves, RIGHT);
        final double expected = -sheet.getSkew().getSlope();
        final double lean = Math.max(
                Math.abs(left.slope - expected),
                Math.abs(right.slope - expected));
        logger.debug("Lean left:{} right:{} expected:{}", left.slope, right.slope, expected);

        if ((lean < constants.minLean.getValue()) || (lean > constants.maxLean.getValue())) {
            return false;
        }

        final Point2D[] corners = new Point2D[] {
                left.cornerOf(staves.get(0), true),
                right.cornerOf(staves.get(0), true),
                right.cornerOf(staves.get(staves.size() - 1), false),
                left.cornerOf(staves.get(staves.size() - 1), false) };

        logger.info("Straightening the page, lean: {}", String.format("%.3f", lean));

        final Picture picture = sheet.getPicture();
        final RunTable table = new RunTableFactory(Orientation.VERTICAL).createTable(
                buildBinary(picture, corners));

        picture.disposeSource(Picture.SourceKey.BINARY);
        picture.setTable(Picture.TableKey.BINARY, table, true);

        return true;
    }

    //-------------//
    // buildBinary //
    //-------------//
    /**
     * Build the straightened binary image, preferably from the gray image which gives much better
     * barlines and staff lines.
     *
     * @param picture the sheet picture
     * @param corners the music corners
     * @return the straightened binary image
     */
    private ByteProcessor buildBinary (Picture picture,
                                       Point2D[] corners)
    {
        final boolean hadGray = picture.hasImage(Picture.ImageKey.GRAY);
        final ByteProcessor gray = picture.getSource(Picture.SourceKey.GRAY);

        if ((gray != null) //
                && (gray.getWidth() == picture.getWidth())
                && (gray.getHeight() == picture.getHeight())) {
            final ByteProcessor target = warp(gray, corners);

            // Gray image has been reloaded just for this purpose
            if (!hadGray) {
                picture.disposeSource(Picture.SourceKey.GRAY);
                picture.discardImage(Picture.ImageKey.GRAY);
            }

            return sheet.getStub().getBinarizationFilter().getFilter(target).filteredImage();
        }

        final ByteProcessor target = warp(picture.getSource(Picture.SourceKey.BINARY), corners);
        target.threshold(127);

        return target;
    }

    //~ Static Methods -----------------------------------------------------------------------------

    //------//
    // warp //
    //------//
    /**
     * Map the quadrilateral defined by the corners onto a rectangle.
     * <p>
     * The mapping is linear along each row and along each side. Unlike a perspective mapping, it
     * keeps the same interline value from top to bottom.
     *
     * @param source  the source image
     * @param corners the corners: top left, top right, bottom right, bottom left
     * @return a new image, of same dimension
     */
    static ByteProcessor warp (ByteProcessor source,
                               Point2D[] corners)
    {
        final Point2D tl = corners[0];
        final Point2D tr = corners[1];
        final Point2D br = corners[2];
        final Point2D bl = corners[3];

        // Target rectangle
        final double rectWidth = (tl.distance(tr) + bl.distance(br)) / 2;
        // (height is measured vertically, to keep the rows spacing and thus crisp staff lines)
        final double rectHeight = ((bl.getY() - tl.getY()) + (br.getY() - tr.getY())) / 2;
        final double x0 = (tl.getX() + bl.getX()) / 2;
        final double y0 = (tl.getY() + tr.getY()) / 2;

        final int width = source.getWidth();
        final int height = source.getHeight();
        final ByteProcessor target = new ByteProcessor(width, height);

        for (int v = 0; v < height; v++) {
            final double t = (v - y0) / rectHeight;

            // Source points on left and right sides for this row
            final double xl = tl.getX() + (t * (bl.getX() - tl.getX()));
            final double yl = tl.getY() + (t * (bl.getY() - tl.getY()));
            final double xr = tr.getX() + (t * (br.getX() - tr.getX()));
            final double yr = tr.getY() + (t * (br.getY() - tr.getY()));

            for (int u = 0; u < width; u++) {
                final double r = (u - x0) / rectWidth;
                final double x = xl + (r * (xr - xl));
                final double y = yl + (r * (yr - yl));
                target.set(u, v, (int) Math.rint(valueAt(source, x, y)));
            }
        }

        return target;
    }

    //---------//
    // valueAt //
    //---------//
    /** Bilinear interpolation, with a white background. */
    private static double valueAt (ByteProcessor source,
                                   double x,
                                   double y)
    {
        final int x0 = (int) Math.floor(x);
        final int y0 = (int) Math.floor(y);

        if ((x0 < 0) || (y0 < 0) || (x0 + 1 >= source.getWidth())
                || (y0 + 1 >= source.getHeight())) {
            return 255;
        }

        final double dx = x - x0;
        final double dy = y - y0;

        return ((1 - dy) * (((1 - dx) * source.get(x0, y0)) + (dx * source.get(x0 + 1, y0))))
                + (dy * (((1 - dx) * source.get(x0, y0 + 1)) + (dx * source.get(x0 + 1, y0 + 1))));
    }

    //~ Inner Classes ------------------------------------------------------------------------------

    //-----------//
    // Constants //
    //-----------//
    private static class Constants
            extends ConstantSet
    {
        private final Constant.Integer minStaffCount = new Constant.Integer(
                "staves",
                4,
                "Minimum number of staves to measure page lean");

        private final Constant.Double minLean = new Constant.Double(
                "tangent",
                0.04,
                "Minimum page lean for straightening");

        private final Constant.Double maxLean = new Constant.Double(
                "tangent",
                0.2,
                "Maximum plausible page lean");
    }

    //------//
    // Side //
    //------//
    /** The line, close to vertical, that goes through staff ends on one side: x = slope*y + x0. */
    private static class Side
    {
        final double slope;

        final double x0;

        Side (List<Staff> staves,
              HorizontalSide side)
        {
            final int n = staves.size();
            final double[] slopes = new double[n - 1];
            final double[] offsets = new double[n];

            for (int i = 1; i < n; i++) {
                final Point2D p = endOf(staves.get(i - 1), side);
                final Point2D q = endOf(staves.get(i), side);
                slopes[i - 1] = (q.getX() - p.getX()) / (q.getY() - p.getY());
            }

            slope = median(slopes);

            for (int i = 0; i < n; i++) {
                final Point2D p = endOf(staves.get(i), side);
                offsets[i] = p.getX() - (slope * p.getY());
            }

            x0 = median(offsets);
        }

        /** Intersection of this side with top or bottom line of the provided staff. */
        Point2D cornerOf (Staff staff,
                          boolean top)
        {
            final LineInfo line = top ? staff.getFirstLine() : staff.getLastLine();
            final Point2D p = line.getEndPoint(LEFT);
            final Point2D q = line.getEndPoint(RIGHT);
            final double s = (q.getY() - p.getY()) / (q.getX() - p.getX());
            final double y = (p.getY() + (s * (x0 - p.getX()))) / (1 - (s * slope));

            return new Point2D.Double((slope * y) + x0, y);
        }

        private static Point2D endOf (Staff staff,
                                      HorizontalSide side)
        {
            return new Point2D.Double(
                    staff.getAbscissa(side),
                    staff.getFirstLine().getEndPoint(side).getY());
        }

        private static double median (double[] values)
        {
            final double[] sorted = values.clone();
            Arrays.sort(sorted);
            final int mid = sorted.length / 2;

            return ((sorted.length % 2) == 1) ? sorted[mid] : ((sorted[mid - 1] + sorted[mid]) / 2);
        }
    }
}
