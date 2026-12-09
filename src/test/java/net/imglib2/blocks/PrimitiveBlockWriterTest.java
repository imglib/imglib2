/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.function.IntFunction;

import net.imglib2.Cursor;
import net.imglib2.FinalInterval;
import net.imglib2.Interval;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.converter.Converters;
import net.imglib2.img.NativeImg;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.img.basictypeaccess.IntAccess;
import net.imglib2.img.basictypeaccess.array.ArrayDataAccess;
import net.imglib2.img.basictypeaccess.array.DirtyIntArray;
import net.imglib2.img.basictypeaccess.array.IntArray;
import net.imglib2.img.basictypeaccess.nio.IntBufferAccess;
import net.imglib2.img.cell.Cell;
import net.imglib2.img.cell.CellGrid;
import net.imglib2.img.cell.CellImg;
import net.imglib2.img.cell.CellImgFactory;
import net.imglib2.img.list.ListImg;
import net.imglib2.img.list.ListLocalizingCursor;
import net.imglib2.img.planar.PlanarImg;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.integer.IntType;
import net.imglib2.type.numeric.real.FloatType;
import net.imglib2.util.Fraction;
import net.imglib2.util.Intervals;
import net.imglib2.view.Views;
import org.junit.Test;

public class PrimitiveBlockWriterTest
{
	private static final int SENTINEL = -1;

	static final long[] DIMS = { 7, 5, 4 };

	/**
	 * Cell size for {@link Root#CELL}. Does not divide {@link #DIMS}, so there
	 * are truncated cells at the max border.
	 */
	static final int[] CELL_DIMS = { 3, 2, 3 };

	/**
	 * Create the {@code PrimitiveBlockWriter} under test. Uses {@code FAIL},
	 * so that this cannot silently test the fall-back instead.
	 * {@link FallbackPrimitiveBlockWriterTest} overrides it.
	 */
	protected < T extends NativeType< T > > PrimitiveBlockWriter< T > createWriter( final RandomAccessibleInterval< T > view )
	{
		return PrimitiveBlockWriter.of( view, PrimitiveBlocks.OnFallback.FAIL );
	}

	enum Root
	{
		ARRAY, PLANAR, CELL
	}

	/**
	 * Create a {@code DIMS}-sized {@code IntType} image of the given {@code
	 * root} kind, with accesses (one per image, plane, or cell) created by
	 * {@code createAccess}. Built by hand, so that any {@code IntAccess} (dirty,
	 * buffer-backed) can be used for every root kind.
	 */
	static < A extends IntAccess & ArrayDataAccess< A > > NativeImg< IntType, A > createImg( final Root root, final IntFunction< A > createAccess )
	{
		final int n = DIMS.length;
		final Fraction entitiesPerPixel = new Fraction();
		switch ( root )
		{
		case ARRAY:
		{
			final ArrayImg< IntType, A > img = new ArrayImg<>( createAccess.apply( ( int ) Intervals.numElements( DIMS ) ), DIMS, entitiesPerPixel );
			img.setLinkedType( new IntType( img ) );
			return img;
		}
		case PLANAR:
		{
			final int numSlices = ( int ) ( Intervals.numElements( DIMS ) / ( DIMS[ 0 ] * DIMS[ 1 ] ) );
			final List< A > slices = new ArrayList<>();
			for ( int i = 0; i < numSlices; ++i )
				slices.add( createAccess.apply( ( int ) ( DIMS[ 0 ] * DIMS[ 1 ] ) ) );
			final PlanarImg< IntType, A > img = new PlanarImg<>( slices, DIMS, entitiesPerPixel );
			img.setLinkedType( new IntType( img ) );
			return img;
		}
		case CELL:
		default:
		{
			final CellGrid grid = new CellGrid( DIMS, CELL_DIMS );
			final long[] gridDimensions = grid.getGridDimensions();
			final ListImg< Cell< A > > cells = new ListImg<>( gridDimensions, new Cell<>( new int[] { 1 }, new long[] { 1 }, null ) );
			final long[] cellGridPosition = new long[ n ];
			final ListLocalizingCursor< Cell< A > > cellCursor = cells.localizingCursor();
			while ( cellCursor.hasNext() )
			{
				cellCursor.fwd();
				cellCursor.localize( cellGridPosition );
				final long[] cellMin = new long[ n ];
				final CellGrid.CellDimensionsAndSteps dimsAndSteps = grid.getCellDimensions( cellGridPosition, cellMin );
				cellCursor.set( new Cell<>( dimsAndSteps, cellMin, createAccess.apply( ( int ) dimsAndSteps.numPixels() ) ) );
			}
			final CellImg< IntType, A > img = new CellImg<>( new CellImgFactory<>( new IntType(), CELL_DIMS ), grid, cells, entitiesPerPixel );
			img.setLinkedType( new IntType( img ) );
			return img;
		}
		}
	}

	/**
	 * Create a {@code DIMS}-sized {@code IntType} image of the given {@code
	 * root} kind, filled with {@code SENTINEL}.
	 */
	static < A extends IntAccess & ArrayDataAccess< A > > NativeImg< IntType, A > createSentinelImg( final Root root, final IntFunction< A > createAccess )
	{
		final NativeImg< IntType, A > img = createImg( root, createAccess );
		Views.flatIterable( img ).forEach( t -> t.set( SENTINEL ) );
		return img;
	}

	static ArrayImg< IntType, IntArray > createImg()
	{
		final ArrayImg< IntType, IntArray > img = ArrayImgs.ints( DIMS );
		Arrays.fill( img.update( null ).getCurrentStorageArray(), SENTINEL );
		return img;
	}

	/**
	 * Values of {@code img} in flat iteration order, read through a cursor
	 * (independent of {@code PrimitiveBlocks}).
	 */
	static int[] values( final RandomAccessibleInterval< IntType > img )
	{
		final int[] values = new int[ ( int ) Intervals.numElements( img ) ];
		final Cursor< IntType > c = Views.flatIterable( img ).cursor();
		for ( int i = 0; i < values.length; ++i )
			values[ i ] = c.next().get();
		return values;
	}

	private static class TestView
	{
		final String name;

		final Function< RandomAccessibleInterval< IntType >, RandomAccessibleInterval< IntType > > view;

		TestView( final String name, final Function< RandomAccessibleInterval< IntType >, RandomAccessibleInterval< IntType > > view )
		{
			this.name = name;
			this.view = view;
		}
	}

	private static List< TestView > views()
	{
		final List< TestView > views = new ArrayList<>();
		views.add( new TestView( "identity", img -> img ) );
		views.add( new TestView( "translate", img -> Views.translate( img, 3, -2, 10 ) ) );
		views.add( new TestView( "rotate(0,1)", img -> Views.rotate( img, 0, 1 ) ) );
		views.add( new TestView( "rotate(1,2)", img -> Views.rotate( img, 1, 2 ) ) );
		views.add( new TestView( "permute(0,2)", img -> Views.permute( img, 0, 2 ) ) );
		views.add( new TestView( "invertAxis(1)", img -> Views.invertAxis( img, 1 ) ) );
		views.add( new TestView( "invertAxis(0) rotate(0,2)", img -> Views.rotate( Views.invertAxis( img, 0 ), 0, 2 ) ) );
		views.add( new TestView( "zeroMin translate rotate", img -> Views.zeroMin( Views.rotate( Views.translate( img, 5, 6, 7 ), 2, 0 ) ) ) );
		views.add( new TestView( "hyperSlice(2,1)", img -> Views.hyperSlice( img, 2, 1 ) ) );
		views.add( new TestView( "hyperSlice(0,3)", img -> Views.hyperSlice( img, 0, 3 ) ) );
		views.add( new TestView( "hyperSlice(1,4) rotate(0,1)", img -> Views.rotate( Views.hyperSlice( img, 1, 4 ), 0, 1 ) ) );
		views.add( new TestView( "rotate(0,2) hyperSlice(0,-2) invertAxis", img -> Views.invertAxis( Views.hyperSlice( Views.rotate( img, 0, 2 ), 0, -2 ), 1 ) ) );
		views.add( new TestView( "fluent permute", img -> img.view().permute( 1, 2 ) ) );
		return views;
	}

	/**
	 * Write {@code block} into {@code view} pixel by pixel. Pixels outside
	 * {@code view} are skipped.
	 * <p>
	 * {@code PrimitiveBlockWriter} leaves writing outside the target undefined.
	 * Blocks that are not contained in the view test what both implementations
	 * currently do: skip those pixels, without throwing or touching anything
	 * else. For the views in {@link #views()}, the interval of the view is
	 * exactly the root image mapped through the view transform, so skipping
	 * outside the root (optimized) and outside the view (fall-back) coincide.
	 */
	static void writeReference( final RandomAccessibleInterval< IntType > view, final long[] pos, final int[] size, final int[] block )
	{
		final int n = pos.length;
		final RandomAccess< IntType > ra = view.randomAccess();
		final long[] p = new long[ n ];
		final int[] x = new int[ n ];
		for ( int i = 0; i < block.length; ++i )
		{
			for ( int d = 0, r = i; d < n; ++d )
			{
				x[ d ] = r % size[ d ];
				r /= size[ d ];
				p[ d ] = pos[ d ] + x[ d ];
			}
			if ( Intervals.contains( view, Point.wrap( p ) ) )
				ra.setPositionAndGet( p ).set( block[ i ] );
		}
	}

	@Test
	public void testAgainstReference()
	{
		final Random random = new Random( 1 );
		for ( final Root root : Root.values() )
			for ( final boolean buffer : new boolean[] { false, true } )
				for ( final TestView tv : views() )
				{
					final String name = root + ( buffer ? " (buffer)" : "" ) + ", " + tv.name;
					final NativeImg< IntType, ? > img = buffer
							? createSentinelImg( root, IntBufferAccess::new )
							: createSentinelImg( root, IntArray::new );
					final ArrayImg< IntType, IntArray > ref = createImg();
					final RandomAccessibleInterval< IntType > imgView = tv.view.apply( img );
					final RandomAccessibleInterval< IntType > refView = tv.view.apply( ref );
					final PrimitiveBlockWriter< IntType > writer = createWriter( imgView );
					assertEquals( imgView.numDimensions(), writer.numDimensions() );

					for ( final Interval block : blocks( imgView, random ) )
					{
						final long[] pos = block.minAsLongArray();
						final int[] size = blockSize( block );
						final int[] data = new int[ ( int ) Intervals.numElements( block ) ];
						for ( int i = 0; i < data.length; ++i )
							data[ i ] = random.nextInt( 1000 );

						writer.write( pos, data, size );
						writeReference( refView, pos, size, data );
						assertArrayEquals( name + ", block " + Intervals.toString( block ),
								ref.update( null ).getCurrentStorageArray(),
								values( img ) );

						// read back the part that is inside the view
						final Interval inside = Intervals.intersect( block, imgView );
						if ( !Intervals.isEmpty( inside ) )
						{
							final int[] actual = new int[ ( int ) Intervals.numElements( inside ) ];
							PrimitiveBlocks.of( imgView, PrimitiveBlocks.OnFallback.FAIL ).copy( inside, actual );
							final int[] expected = new int[ actual.length ];
							PrimitiveBlocks.of( refView, PrimitiveBlocks.OnFallback.FAIL ).copy( inside, expected );
							assertArrayEquals( name, expected, actual );
						}
					}
				}
	}

	static int[] blockSize( final Interval interval )
	{
		final int[] size = new int[ interval.numDimensions() ];
		Arrays.setAll( size, d -> ( int ) interval.dimension( d ) );
		return size;
	}

	/**
	 * Blocks covering the whole view, entirely outside it (before min and
	 * past max, along one and along all dimensions), straddling each border,
	 * and random ones.
	 */
	static List< Interval > blocks( final Interval view, final Random random )
	{
		final int n = view.numDimensions();
		final List< Interval > blocks = new ArrayList<>();
		blocks.add( new FinalInterval( view ) );
		blocks.add( Intervals.translate( new FinalInterval( view ), -view.dimension( 0 ) - 1, 0 ) );
		blocks.add( Intervals.translate( new FinalInterval( view ), view.dimension( n - 1 ) + 1, n - 1 ) );
		// entirely outside in all dimensions at once (diagonally)
		final long[] before = new long[ n ];
		final long[] past = new long[ n ];
		for ( int d = 0; d < n; ++d )
		{
			before[ d ] = -view.dimension( d ) - 1;
			past[ d ] = view.dimension( d ) + 1;
		}
		blocks.add( Intervals.translate( new FinalInterval( view ), before ) );
		blocks.add( Intervals.translate( new FinalInterval( view ), past ) );
		for ( int d = 0; d < n; ++d )
		{
			blocks.add( Intervals.translate( new FinalInterval( view ), -2, d ) );
			blocks.add( Intervals.translate( new FinalInterval( view ), 2, d ) );
		}
		for ( int i = 0; i < 200; ++i )
		{
			final long[] min = new long[ n ];
			final long[] max = new long[ n ];
			for ( int d = 0; d < n; ++d )
			{
				min[ d ] = view.min( d ) - 3 + random.nextInt( ( int ) view.dimension( d ) + 6 );
				max[ d ] = min[ d ] + random.nextInt( ( int ) view.dimension( d ) + 2 );
			}
			blocks.add( new FinalInterval( min, max ) );
		}
		return blocks;
	}

	@Test
	public void testThreadSafeAndIndependentCopy()
	{
		for ( final Root root : Root.values() )
		{
			final NativeImg< IntType, ? > img = createSentinelImg( root, IntArray::new );
			final RandomAccessibleInterval< IntType > view = Views.rotate( img, 0, 2 );
			final PrimitiveBlockWriter< IntType > writer = createWriter( view );
			final int[] data = new int[ ( int ) Intervals.numElements( view ) ];
			Arrays.setAll( data, i -> i );
			final long[] min = view.minAsLongArray();
			final int[] size = blockSize( view );
			for ( final PrimitiveBlockWriter< IntType > w : Arrays.asList( writer.threadSafe(), writer.independentCopy(), writer.threadSafe().independentCopy() ) )
			{
				Views.flatIterable( img ).forEach( t -> t.set( SENTINEL ) );
				w.write( min, data, size );
				final int[] actual = new int[ data.length ];
				PrimitiveBlocks.of( view ).copy( min, actual, size );
				assertArrayEquals( root.toString(), data, actual );
			}
		}
	}

	/**
	 * Exactly the accesses (image, plane, or cell) that are written to are
	 * marked dirty.
	 */
	@Test
	public void testDirty()
	{
		for ( final Root root : Root.values() )
		{
			final List< DirtyIntArray > accesses = new ArrayList<>();
			final NativeImg< IntType, DirtyIntArray > img = createImg( root, numEntities -> {
				final DirtyIntArray access = new DirtyIntArray( numEntities );
				accesses.add( access );
				return access;
			} );
			final PrimitiveBlockWriter< IntType > writer = createWriter( img );

			// entirely outside: nothing written, not dirty
			writer.write( new long[] { 10, 0, 0 }, new int[ 8 ], new int[] { 2, 2, 2 } );
			assertEquals( root.toString(), 0, numDirty( accesses ) );

			// a single pixel: exactly one access dirty
			writer.write( new long[] { 4, 3, 2 }, new int[ 1 ], new int[] { 1, 1, 1 } );
			assertEquals( root.toString(), 1, numDirty( accesses ) );

			// everything: all accesses dirty
			writer.write( new long[ 3 ], new int[ ( int ) Intervals.numElements( DIMS ) ], blockSize( img ) );
			assertEquals( root.toString(), accesses.size(), numDirty( accesses ) );
		}
	}

	private static int numDirty( final List< DirtyIntArray > accesses )
	{
		int count = 0;
		for ( final DirtyIntArray access : accesses )
			if ( access.isDirty() )
				++count;
		return count;
	}

	@Test
	public void testUnsupported()
	{
		final ArrayImg< IntType, IntArray > img = ArrayImgs.ints( DIMS );
		assertSupported( true, true, img );
		assertSupported( true, true, Views.rotate( Views.hyperSlice( img, 1, 2 ), 0, 1 ) );
		assertSupported( true, true, createImg( Root.PLANAR, IntArray::new ) );
		assertSupported( true, true, new CellImgFactory<>( new IntType(), 3 ).create( DIMS ) );

		// not supported at all: writes would be lost or land on image pixels
		assertSupported( false, false, Views.interval( Views.extendZero( img ), img ) );
		assertSupported( false, false, Views.interval( Views.extendBorder( img ), img ) );
		assertSupported( false, false, Views.interval( Views.extendMirrorSingle( img ), img ) );
		assertSupported( false, false, Converters.convert( ( RandomAccessibleInterval< IntType > ) img, ( a, b ) -> b.set( a.get() ), new FloatType() ) );
		// ... also above a View that cannot be analyzed (ViewNode.analyze leaves the partial node list)
		assertSupported( false, false, Views.interval( Views.extendBorder( Views.subsample( img, 2 ) ), Views.subsample( img, 2 ) ) );
		assertSupported( false, false, Converters.convert( ( RandomAccessibleInterval< IntType > ) Views.subsample( img, 2 ), ( a, b ) -> b.set( a.get() ), new FloatType() ) );

		// fall-back only
		assertSupported( false, true, Views.addDimension( img, 0, 2 ) );
		assertSupported( false, true, Views.subsample( img, 2 ) );
		assertSupported( false, true, new ListImg<>( DIMS, new IntType() ) );
	}

	private static void assertSupported( final boolean optimized, final boolean fallback, final RandomAccessibleInterval< ? > view )
	{
		assertEquals( "optimized: " + view, optimized, PrimitiveBlockWriter.isSupported( view, PrimitiveBlocks.OnFallback.FAIL ) );
		assertEquals( "fallback: " + view, fallback, PrimitiveBlockWriter.isSupported( view, PrimitiveBlocks.OnFallback.ACCEPT ) );
	}
}
